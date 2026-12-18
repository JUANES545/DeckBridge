package com.example.deckbridge.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.MainThread
import com.example.deckbridge.BuildConfig
import com.example.deckbridge.R
import com.example.deckbridge.logging.DeckBridgeLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** State and launch reservations live on the application main scope, not the Home destination. */
class AppUpdateManager(private val appContext: Context, private val scope: CoroutineScope) {
    private val session = UpdateSession()
    val state = session.state
    private val prefs = appContext.getSharedPreferences("deckbridge_update", Context.MODE_PRIVATE)
    private val downloads get() = appContext.getSystemService(DownloadManager::class.java)
    private val http = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()
    private var poll: Job? = null

    private fun canInstall() = Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
        appContext.packageManager.canRequestPackageInstalls()

    @MainThread
    fun onActivityResumed() {
        session.resume(canInstall())
    }

    @MainThread
    fun checkForUpdate(manual: Boolean = false) {
        if (!session.beginCheck(manual)) return
        val dismissed = prefs.getString(DISMISSED, "").orEmpty()
        val cached = pending()
        if (!manual && cached != null && cached.latestVersion != dismissed) {
            val id = downloadId()
            session.restore(cached, id, canInstall())
            if (id != null) pollDownload(id, cached)
            return
        }
        scope.launch {
            try {
                val info = withContext(Dispatchers.IO) {
                    val req = Request.Builder()
                        .url("https://api.github.com/repos/JUANES545/DeckBridge/releases/latest")
                        .header("Accept", "application/vnd.github+json")
                        .build()
                    http.newCall(req).execute().use { response ->
                        if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                        releaseInfo(requireNotNull(response.body).string(), BuildConfig.VERSION_NAME)
                    }
                }
                session.finishCheck(info, dismissed)
                if (info != null && info.apkDownloadUrl == cached?.apkDownloadUrl &&
                    state.value is UpdateState.Available && downloadId() != null
                ) {
                    val id = checkNotNull(downloadId())
                    session.restore(info, id, canInstall())
                    pollDownload(id, info)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DeckBridgeLog.state("update: check failed (${e.javaClass.simpleName})")
                session.checkFailed()
            }
        }
    }

    @MainThread
    fun dismiss() {
        val info = state.value.infoOrNull ?: return
        if (state.value is UpdateState.Downloading) return
        prefs.edit().putString(DISMISSED, info.latestVersion).apply()
        poll?.cancel()
        session.dismiss()
    }

    @MainThread
    fun startDownloadOrRequestPermission() {
        val available = state.value as? UpdateState.Available ?: return
        savePending(available.info)
        val info = session.requestDownload(canInstall()) ?: return
        val existing = downloadId()
        if (existing != null) {
            pollDownload(existing, info)
            return
        }
        try {
            // DownloadManager owns the cache and grants the installer access via its content URI.
            val request = DownloadManager.Request(Uri.parse(info.apkDownloadUrl))
                .setTitle("DeckBridge ${info.latestVersion}")
                .setDescription(appContext.getString(R.string.update_downloading, info.latestVersion))
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setMimeType(APK_TYPE)
            val id = checkNotNull(downloads).enqueue(request)
            check(id > 0)
            prefs.edit().putLong(DOWNLOAD_ID, id).apply()
            pollDownload(id, info)
        } catch (e: RuntimeException) {
            DeckBridgeLog.state("update: enqueue failed (${e.javaClass.simpleName})")
            session.downloadChanged(UpdateState.Available(info, UpdateProblem.DOWNLOAD))
        }
    }

    @MainThread
    fun openInstallPermissionSettings(context: Context) {
        val pending = state.value as? UpdateState.NeedsPermission ?: return
        if (canInstall()) {
            session.resume(true)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            launch(context, pending, Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
        }
    }

    @MainThread
    fun launchInstall(context: Context, apkUri: Uri) {
        val ready = state.value as? UpdateState.ReadyToInstall ?: return
        if (ready.apkUri != apkUri) return
        if (!canInstall()) {
            session.resume(false)
            return
        }
        launch(context, ready, Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, APK_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })
    }

    private fun launch(context: Context, expected: UpdateState, intent: Intent) {
        if (!session.launchOnce(expected)) return
        try {
            context.startActivity(intent)
        } catch (e: RuntimeException) {
            DeckBridgeLog.state("update: cannot open ${intent.action} (${e.javaClass.simpleName})")
            session.launchFailed()
        }
    }

    private fun pollDownload(id: Long, info: UpdateInfo) {
        poll?.cancel()
        poll = scope.launch {
            while (state.value is UpdateState.Downloading) {
                val next = try {
                    withContext(Dispatchers.IO) { queryDownload(checkNotNull(downloads), id, info) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: RuntimeException) {
                    DeckBridgeLog.state("update: query failed (${e.javaClass.simpleName})")
                    UpdateState.Available(info, UpdateProblem.QUERY)
                }
                if (next is UpdateState.Available && next.problem == UpdateProblem.DOWNLOAD) {
                    prefs.edit().remove(DOWNLOAD_ID).apply()
                }
                session.downloadChanged(if (next is UpdateState.ReadyToInstall) next.afterPermissionCheck(canInstall()) else next)
                if (next !is UpdateState.Downloading) return@launch
                delay(600)
            }
        }
    }

    private fun queryDownload(dm: DownloadManager, id: Long, info: UpdateInfo): UpdateState {
        val failed = UpdateState.Available(info, UpdateProblem.DOWNLOAD)
        val cursor = dm.query(DownloadManager.Query().setFilterById(id))
            ?: return UpdateState.Available(info, UpdateProblem.QUERY)
        return cursor.use {
            if (!it.moveToFirst() || it.getString(it.getColumnIndexOrThrow(DownloadManager.COLUMN_URI)) != info.apkDownloadUrl) {
                return@use failed
            }
            when (it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    val uri = dm.getUriForDownloadedFile(id)
                    if (uri?.scheme != "content") failed else UpdateState.ReadyToInstall(info, uri)
                }
                DownloadManager.STATUS_FAILED -> failed
                else -> {
                    val bytes = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                    val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                    UpdateState.Downloading(info, if (total > 0) (bytes.toFloat() / total).coerceIn(0f, 1f) else -1f)
                }
            }
        }
    }

    private fun downloadId() = prefs.getLong(DOWNLOAD_ID, -1).takeIf { it > 0 }

    private fun savePending(info: UpdateInfo) {
        val edit = prefs.edit()
        if (prefs.getString(PENDING_URL, null) != info.apkDownloadUrl) edit.remove(DOWNLOAD_ID)
        edit.putString(PENDING_URL, info.apkDownloadUrl).putString(PENDING_VERSION, info.latestVersion)
            .remove(DISMISSED).apply()
    }

    private fun pending(): UpdateInfo? {
        val version = prefs.getString(PENDING_VERSION, null) ?: return null
        val url = prefs.getString(PENDING_URL, null) ?: return null
        if (!isNewerVersion(version, BuildConfig.VERSION_NAME) || !validAsset(version, url)) {
            prefs.edit().remove(PENDING_VERSION).remove(PENDING_URL).remove(DOWNLOAD_ID).apply()
            return null
        }
        return UpdateInfo(version, url, "${RELEASES}tag/v$version")
    }

    companion object {
        private const val DISMISSED = "dismissed_version"
        private const val DOWNLOAD_ID = "download_id"
        private const val PENDING_VERSION = "pending_version"
        private const val PENDING_URL = "pending_url"
        private const val RELEASES = "https://github.com/JUANES545/DeckBridge/releases/"
        private const val APK_TYPE = "application/vnd.android.package-archive"
        private val versionPattern = Regex("""\d+\.\d+\.\d+""")

        private fun validAsset(version: String, url: String): Boolean {
            val prefix = "${RELEASES}download/v$version/"
            return versionPattern.matches(version) && url.startsWith(prefix) &&
                url.removePrefix(prefix).matches(Regex("""[A-Za-z0-9._-]+\.apk"""))
        }

        internal fun releaseInfo(body: String, current: String): UpdateInfo? {
            val json = JSONObject(body)
            val version = json.getString("tag_name").removePrefix("v")
            require(versionPattern.matches(version))
            if (!isNewerVersion(version, current)) return null
            val assets = json.getJSONArray("assets")
            val url = (0 until assets.length()).asSequence()
                .map { assets.getJSONObject(it).optString("browser_download_url") }
                .first { validAsset(version, it) }
            return UpdateInfo(version, url, json.optString("html_url"))
        }

        fun isNewerVersion(latest: String, current: String): Boolean {
            val l = parseVer(latest)
            val c = parseVer(current)
            for (i in 0 until maxOf(l.size, c.size)) {
                val lv = l.getOrElse(i) { 0 }
                val cv = c.getOrElse(i) { 0 }
                if (lv != cv) return lv > cv
            }
            return false
        }

        private fun parseVer(v: String) = v.trimStart('v').split(".").map { it.toIntOrNull() ?: 0 }
    }
}
