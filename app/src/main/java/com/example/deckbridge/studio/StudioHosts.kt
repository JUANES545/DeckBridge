package com.example.deckbridge.studio

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.example.deckbridge.actions.ActionDispatcher
import com.example.deckbridge.domain.model.HostPlatform
import com.example.deckbridge.domain.model.ResolvedAction
import com.example.deckbridge.lan.LanActionJsonFactory
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class Receipt { NONE, SENDING, CONFIRMED, REJECTED, UNKNOWN }
enum class StudioRoute { LOCKED, STANDARD, SECURE }

internal fun storedRoute(db: JSONObject): StudioRoute = when {
    !db.has("selected") -> if (db.length() == 0) StudioRoute.STANDARD else StudioRoute.LOCKED
    db.getString("selected") == "standard" -> StudioRoute.STANDARD
    db.optJSONObject(db.getString("selected")) != null -> StudioRoute.SECURE
    else -> StudioRoute.LOCKED
}

data class StudioConnection(
    val route: StudioRoute = StudioRoute.LOCKED,
    val hosts: List<StudioHost> = emptyList(),
    val selected: StudioHost? = null,
    val status: StudioStatus? = null,
    val receipt: Receipt = Receipt.NONE,
    val error: String? = null,
    val bindings: Map<String, String> = emptyMap(),
    val grants: Set<SequenceGrant> = emptySet(),
)

private class StudioVault(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "studio-hosts.bin"))
    private val alias = "DeckBridge.Studio.v1"

    private fun key(create: Boolean): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        check(create)
        return KeyGenerator.getInstance("AES", "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build())
            generateKey()
        }
    }

    fun read(): JSONObject {
        val bytes = try { file.readFully() } catch (e: FileNotFoundException) {
            if (file.baseFile.exists()) throw e
            return JSONObject()
        }
        require(bytes.size > 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        return JSONObject(String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8))
    }

    fun write(data: JSONObject) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(true))
        val bytes = cipher.iv + cipher.doFinal(data.toString().toByteArray())
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }
}

/** A selected Studio target never falls through to an unencrypted transport. */
class StudioHosts(context: Context, private val scope: CoroutineScope) : ActionDispatcher {
    private val vault = StudioVault(context)
    private val lock = Mutex()
    private val mutable = MutableStateFlow(StudioConnection())
    val connection = mutable.asStateFlow()
    private class Session(val api: StudioTransport, val token: String)
    @Volatile private var session: Session? = null
    private var poll: Job? = null
    private var visible = false
    private var db = JSONObject()
    private val loaded = scope.async(Dispatchers.IO) { vault.read() }

    init {
        scope.launch {
            try {
                lock.withLock {
                    db = loaded.await()
                    val route = storedRoute(db)
                    val host = if (route == StudioRoute.SECURE) db.getJSONObject(db.getString("selected")).host() else null
                    activate(host, route)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                mutable.update { it.copy(error = "Keystore") }
            }
        }
    }

    private fun JSONObject.host() = StudioHost(getString("address"), getInt("port"), getString("fp"))

    private fun publish() {
        val hosts = db.keys().asSequence().filterNot { it == "selected" }.map { db.getJSONObject(it).host() }.toList()
        val current = mutable.value.selected
        val links = current?.let { db.optJSONObject(it.fingerprint)?.optJSONObject("bindings") }
        mutable.update { it.copy(hosts = hosts, bindings = links?.keys()?.asSequence()?.associateWith { key ->
            links.getString(key)
        }.orEmpty()) }
    }

    private suspend fun save(next: JSONObject) {
        withContext(Dispatchers.IO + NonCancellable) { vault.write(next) }
        db = next
        publish()
    }

    suspend fun pair(invitation: StudioInvitation) = lock.withLock {
        loaded.await()
        val host = invitation.host
        require(!db.has(host.fingerprint) && mutable.value.hosts.size < 16)
        val id = UUID.randomUUID().toString()
        val token = StudioTransport(host).pair(invitation.invite, id)
        withContext(NonCancellable) {
            save(JSONObject(db.toString()).put(host.fingerprint, JSONObject()
                .put("fp", host.fingerprint).put("address", host.address).put("port", host.port)
                .put("token", token).put("device", id)))
        }
    }

    suspend fun forget(host: StudioHost) = lock.withLock {
        val active = mutable.value.selected == host
        val next = JSONObject(db.toString()).apply {
            remove(host.fingerprint)
            if (active) put("selected", "locked")
        }
        save(next)
        if (active) activate(null, StudioRoute.LOCKED)
    }

    suspend fun bind(app: String, profile: String?) = lock.withLock {
        val current = requireNotNull(mutable.value.selected)
        require(app.isNotBlank() && app.length <= 256)
        val next = JSONObject(db.toString())
        val saved = next.getJSONObject(current.fingerprint)
        val links = saved.optJSONObject("bindings") ?: JSONObject()
        if (profile == null) links.remove(app) else links.put(app, profile)
        saved.put("bindings", links)
        save(next)
    }

    suspend fun select(host: StudioHost?) = lock.withLock {
        loaded.await()
        if (host != null) require(host in mutable.value.hosts)
        val next = JSONObject(db.toString()).put("selected", host?.fingerprint ?: "standard")
        withContext(NonCancellable) {
            save(next)
            activate(host, storedRoute(next))
        }
    }

    private fun activate(host: StudioHost?, route: StudioRoute) {
        poll?.cancel()
        session = host?.let { Session(StudioTransport(it), db.getJSONObject(it.fingerprint).getString("token")) }
        mutable.value = StudioConnection(route = route, hosts = mutable.value.hosts, selected = host)
        publish()
        refresh()
    }

    fun foreground(active: Boolean) {
        visible = active
        refresh()
    }

    fun authorize(grant: SequenceGrant, enabled: Boolean) {
        mutable.update { current ->
            require(current.selected == grant.host)
            if (enabled) {
                val status = requireNotNull(current.status)
                require(grant.steps.all(status::allows))
            }
            current.copy(grants = if (enabled) current.grants + grant else current.grants - grant)
        }
    }

    fun revokeSequences() {
        mutable.update { it.copy(grants = emptySet()) }
    }

    private fun refresh() {
        poll?.cancel()
        val target = session ?: return
        if (!visible) {
            mutable.update { it.copy(status = null) }
            return
        }
        poll = scope.launch {
            var pause = 1000L
            while (isActive && target === session) {
                try {
                    val status = target.api.status(target.token)
                    if (target !== session) return@launch
                    mutable.update { it.copy(status = status, error = null) }
                    pause = 1000L
                    delay(3000L)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (target !== session) return@launch
                    mutable.update { it.copy(status = null, error = when (e) {
                        is StudioHttpError -> "HTTP ${e.code}"
                        else -> if (e.isCertificateDateError()) "TLS_DATE" else "TLS"
                    }) }
                    if (e is StudioHttpError && e.code == 401) return@launch
                    delay(pause)
                    pause = (pause * 2).coerceAtMost(30000L)
                }
            }
        }
    }

    suspend fun config(): ByteArray? {
        val target = requireNotNull(session)
        return target.api.config(target.token).also { check(session === target) }
    }

    override suspend fun dispatch(resolved: ResolvedAction): Result<Unit> {
        val body = LanActionJsonFactory.actionJsonOrNull(resolved)
            ?: return Result.failure(IllegalArgumentException("Unsupported action"))
        return send(JSONObject(body), resolved.platform)
    }

    suspend fun send(action: JSONObject, platform: HostPlatform? = null): Result<Unit> {
        val target = session ?: return Result.failure(IllegalStateException("No Studio host"))
        mutable.update { it.copy(receipt = Receipt.SENDING) }
        val receipt = try {
            val status = requireNotNull(mutable.value.status)
            require(action.getString("type") in status.capabilities)
            when (action.getString("type")) {
                "app_launch" -> require(action.getString("app_id") in status.apps)
                "obs_hotkey" -> require(action.getString("id") in status.obs)
                "volume_set" -> require(action.getInt("volume") in 0..100)
            }
            if (platform != null) require((platform == HostPlatform.MAC) == (status.agentOs == "darwin"))
            target.api.action(target.token, action)
            Receipt.CONFIRMED
        } catch (e: CancellationException) {
            if (session === target) mutable.update { it.copy(receipt = Receipt.UNKNOWN) }
            throw e
        } catch (e: Exception) {
            if (e is IllegalArgumentException || (e is StudioHttpError && e.code in listOf(400, 401, 403))) {
                Receipt.REJECTED
            } else Receipt.UNKNOWN
        }
        if (session === target) mutable.update { it.copy(receipt = receipt) }
        return if (receipt == Receipt.CONFIRMED) Result.success(Unit)
        else Result.failure(IllegalStateException(receipt.name))
    }
}
