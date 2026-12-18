package com.example.deckbridge.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.MainThread
import androidx.core.content.FileProvider
import androidx.core.content.edit
import androidx.core.net.toUri
import com.example.deckbridge.BuildConfig
import com.example.deckbridge.logging.DeckBridgeLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Call
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.io.File
import java.io.InterruptedIOException
import java.net.UnknownHostException
import java.net.ConnectException
import java.util.concurrent.TimeUnit

/** State and launch reservations live on the application main scope, not the Home destination. */
class AppUpdateManager(private val appContext: Context, private val scope: CoroutineScope) {
    private val session = UpdateSession()
    val state = session.state
    private val prefs = appContext.getSharedPreferences("deckbridge_update", Context.MODE_PRIVATE)
    private val cache = UpdateCache(appContext.cacheDir)
    private val http = OkHttpClient.Builder().followSslRedirects(false).retryOnConnectionFailure(false)
        .callTimeout(15, TimeUnit.SECONDS).build()
    private val client = http.newBuilder().readTimeout(25, TimeUnit.SECONDS).callTimeout(5, TimeUnit.MINUTES).build()
    private var transferJob: Job? = null
    private var call: Call? = null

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
        val pendingUrl = prefs.getString(PENDING_URL, null)
        scope.launch {
            try {
                val problem = withContext(Dispatchers.IO) {
                    val legacy = retireLegacyDownload()
                    val verified = prefs.getString(VERIFIED_VERSION, "").orEmpty()
                    if (versionPattern.matches(verified) && !isNewerVersion(verified, BuildConfig.VERSION_NAME)) {
                        cache.removeObsolete(prefs.getString(VERIFIED_SHA, null), null)
                        prefs.edit { remove(VERIFIED_VERSION).remove(VERIFIED_SHA) }
                    }
                    legacy
                }
                val info = withContext(Dispatchers.IO) {
                    val req = Request.Builder()
                        .url("https://api.github.com/repos/JUANES545/DeckBridge/releases/latest")
                        .header("Accept", "application/vnd.github+json")
                        .build()
                    http.newCall(req).execute().use { response ->
                        if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                        val body = requireNotNull(response.body).string()
                        val update = releaseInfo(body, BuildConfig.VERSION_NAME)
                        // The first private-cache build saved only the URL, not the verified digest.
                        if (update == null && pendingUrl != null && validAsset(BuildConfig.VERSION_NAME, pendingUrl)) {
                            val asset = JSONObject(body).getJSONArray("assets")
                            for (i in 0 until asset.length()) {
                                val entry = asset.getJSONObject(i)
                                if (entry.optString("browser_download_url") == pendingUrl) {
                                    cache.removeObsolete(entry.optString("digest").removePrefix("sha256:"), null)
                                }
                            }
                        }
                        update
                    }
                }
                session.finishCheck(info, dismissed)
                if (info != null && info.apkDownloadUrl == pendingUrl && state.value is UpdateState.Available) {
                    session.restore(info, canInstall(), problem)
                    if (cache.apk(info).isFile && session.requestDownload(canInstall()) != null) {
                        transfer(info, cacheOnly = true)
                    }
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
    fun dismiss(expected: UpdateState) {
        if (expected is UpdateState.Downloading) {
            if (!session.cancelDownload(expected)) return
            call?.cancel()
            transferJob?.cancel()
            return
        }
        if (state.value != expected) return
        val info = expected.infoOrNull ?: return
        prefs.edit { putString(DISMISSED, info.latestVersion) }
        session.dismiss()
    }

    @MainThread
    fun startDownloadOrRequestPermission() {
        val available = state.value as? UpdateState.Available ?: return
        prefs.edit {
            putString(PENDING_URL, available.info.apkDownloadUrl)
            putString(PENDING_VERSION, available.info.latestVersion)
            remove(DISMISSED)
        }
        val info = session.requestDownload(canInstall()) ?: return
        transfer(info, cacheOnly = false)
    }

    @MainThread
    fun openInstallPermissionSettings(context: Context) {
        val pending = state.value as? UpdateState.NeedsPermission ?: return
        if (canInstall()) {
            session.resume(true)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            launch(context, pending, Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))
        }
    }

    @MainThread
    fun launchInstall(context: Context, apkUri: Uri) {
        val ready = state.value as? UpdateState.ReadyToInstall ?: return
        if (ready.apkUri != apkUri) return
        if (!cache.apk(ready.info).isFile) {
            session.restore(ready.info, canInstall(), UpdateProblem.DOWNLOAD)
            return
        }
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

    private fun transfer(info: UpdateInfo, cacheOnly: Boolean) {
        val downloading = state.value as? UpdateState.Downloading ?: return
        val previous = transferJob
        transferJob = scope.launch {
            // Even a cancelled retry waits for the previous writer to close and delete its partial file.
            if (previous != null) withContext(NonCancellable) { previous.join() }
            ensureActive()
            val request = Request.Builder().url(info.assetUrl).header("Accept", "application/octet-stream").build()
            val active = client.newCall(request)
            call = active
            try {
                val uri = withContext(Dispatchers.IO) {
                    val file = cache.apk(info)
                    if (cacheOnly) {
                        cache.verify(info) { ensureActive() }
                    } else {
                        val part = File(appContext.cacheDir, "deckbridge-update.part")
                        try {
                            active.execute().use { response ->
                                if (response.code != 200) throw IOException("HTTP ${response.code}")
                                part.outputStream().use { output ->
                                    requireNotNull(response.body).byteStream().use { input ->
                                        info.copyVerified(input, output) { progress ->
                                            ensureActive()
                                            launch(Dispatchers.Main.immediate) {
                                                session.downloadChanged(downloading, downloading.copy(progress = progress))
                                            }
                                        }
                                    }
                                }
                            }
                            ensureActive()
                            val directory = requireNotNull(file.parentFile)
                            if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Update cache unavailable")
                            if (!part.renameTo(file)) throw IOException("Cannot publish verified APK")
                        } finally {
                            if (part.exists() && !part.delete()) DeckBridgeLog.state("update: cannot remove partial file")
                        }
                    }
                    cache.removeObsolete(prefs.getString(VERIFIED_SHA, null), info.sha256)
                    prefs.edit {
                        putString(VERIFIED_SHA, info.sha256)
                        putString(VERIFIED_VERSION, info.latestVersion)
                    }
                    FileProvider.getUriForFile(appContext, "${appContext.packageName}.profiles", file)
                }
                session.downloadChanged(downloading, UpdateState.ReadyToInstall(info, uri).afterPermissionCheck(canInstall()))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                DeckBridgeLog.state("update: transfer failed (${e.javaClass.simpleName})")
                val problem = when (e) {
                    is InvalidApk -> UpdateProblem.INTEGRITY
                    is InterruptedIOException -> UpdateProblem.STALLED
                    is UnknownHostException, is ConnectException -> UpdateProblem.NETWORK
                    else -> UpdateProblem.DOWNLOAD
                }
                session.downloadChanged(downloading, UpdateState.Available(info, problem))
            } finally {
                call = null
            }
        }
    }

    // Older builds saved a DownloadManager ID. Never poll it or remove a different request.
    private fun retireLegacyDownload(): UpdateProblem? {
        val id = prefs.getLong(DOWNLOAD_ID, -1)
        if (id <= 0) return null
        val version = prefs.getString(PENDING_VERSION, "").orEmpty()
        val url = prefs.getString(PENDING_URL, "").orEmpty()
        try {
            if (!validAsset(version, url)) return null
            val dm = appContext.getSystemService(DownloadManager::class.java) ?: return UpdateProblem.DOWNLOAD
            dm.query(DownloadManager.Query().setFilterById(id))?.use {
                if (!it.moveToFirst() || it.getString(it.getColumnIndexOrThrow(DownloadManager.COLUMN_URI)) != url ||
                    it.getString(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)) != "DeckBridge $version"
                ) return null
                val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val reason = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                if (dm.remove(id) == 0) DeckBridgeLog.state("update: old download no longer present")
                return when (status) {
                    DownloadManager.STATUS_PAUSED -> if (reason == DownloadManager.PAUSED_WAITING_FOR_NETWORK ||
                        reason == DownloadManager.PAUSED_WAITING_TO_RETRY
                    ) UpdateProblem.NETWORK else UpdateProblem.STALLED
                    DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING -> UpdateProblem.STALLED
                    else -> UpdateProblem.DOWNLOAD
                }
            }
            return null
        } catch (e: RuntimeException) {
            DeckBridgeLog.state("update: cannot retire old download (${e.javaClass.simpleName})")
            return UpdateProblem.DOWNLOAD
        } finally {
            prefs.edit { remove(DOWNLOAD_ID) }
        }
    }

    companion object {
        private const val DISMISSED = "dismissed_version"
        private const val DOWNLOAD_ID = "download_id"
        private const val PENDING_VERSION = "pending_version"
        private const val PENDING_URL = "pending_url"
        private const val VERIFIED_SHA = "verified_sha256"
        private const val VERIFIED_VERSION = "verified_version"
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
            val asset = (0 until assets.length()).asSequence().map { assets.getJSONObject(it) }
                .first { validAsset(version, it.optString("browser_download_url")) }
            val digest = asset.optString("digest")
            require(digest.startsWith("sha256:"))
            return UpdateInfo(version, asset.getString("browser_download_url"), json.optString("html_url"),
                asset.getLong("id"), asset.getLong("size"), digest.removePrefix("sha256:"))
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
