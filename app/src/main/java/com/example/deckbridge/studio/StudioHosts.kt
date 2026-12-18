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

enum class Receipt { NONE, SENDING, CONFIRMED, OFFLINE, BLOCKED, REJECTED, UNKNOWN }
enum class StudioRoute { LOCKED, STANDARD, SECURE }

internal class StudioBackoff {
    private var pauseMs = 1_000L

    fun nextDelayMs(): Long {
        val delay = pauseMs
        pauseMs = (pauseMs * 2).coerceAtMost(10_000L)
        return delay
    }

    fun reset() {
        pauseMs = 1_000L
    }
}

internal fun receiptForFailure(e: Throwable): Receipt = when {
    e is AgentRejected || (e is StudioHttpError && e.code in listOf(400, 401, 403, 404, 422)) -> Receipt.REJECTED
    e is java.net.ConnectException || e is java.net.NoRouteToHostException ||
        e is java.net.UnknownHostException || e is javax.net.ssl.SSLHandshakeException -> Receipt.OFFLINE
    else -> Receipt.UNKNOWN
}

internal fun StudioConnection.blockReason(action: JSONObject, platform: HostPlatform?): Receipt? {
    if (route != StudioRoute.SECURE || selected == null) return Receipt.BLOCKED
    if (status == null) return if (error == "PROTOCOL") Receipt.BLOCKED else Receipt.OFFLINE
    val type = action.optString("type")
    if (type !in status.capabilities) return Receipt.BLOCKED
    if (platform != null && (platform == HostPlatform.MAC) != (status.agentOs == "darwin")) return Receipt.BLOCKED
    val allowed = when (type) {
        "app_launch" -> action.optString("app_id") in status.apps
        "obs_hotkey" -> action.optString("id") in status.obs
        "volume_set" -> (action.opt("volume") as? Int) in 0..100
        "obs_scene" -> action.length() == 2 && status.obsState?.scenes?.contains(action.optString("scene")) == true
        "mixer_set" -> action.length() == 3 && status.mixer.any { it.id == action.optString("id") } &&
            ((action.opt("volume") as? Int) in 0..100 || action.opt("muted") is Boolean)
        "media", "combo", "text", "key", "test_echo", "audio_output_select" -> true
        else -> false
    }
    return if (allowed) null else Receipt.BLOCKED
}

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
    val proposedRevision: String? = null,
)

internal interface HostVault {
    fun read(): JSONObject
    fun write(data: JSONObject)
}

private class StudioVault(context: Context) : HostVault {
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

    override fun read(): JSONObject {
        val bytes = try { file.readFully() } catch (e: FileNotFoundException) {
            if (file.baseFile.exists()) throw e
            return JSONObject()
        }
        require(bytes.size > 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
        return JSONObject(String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8))
    }

    override fun write(data: JSONObject) {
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
class StudioHosts internal constructor(
    private val vault: HostVault,
    private val scope: CoroutineScope,
    private val onStandardSelected: () -> Unit,
) : ActionDispatcher {
    constructor(context: Context, scope: CoroutineScope, onStandardSelected: () -> Unit) :
        this(StudioVault(context), scope, onStandardSelected)
    private val lock = Mutex()
    private val statusLock = Mutex()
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
        if (host == null && mutable.value.route == StudioRoute.STANDARD) return@withLock
        val next = JSONObject(db.toString()).put("selected", host?.fingerprint ?: "standard")
        withContext(NonCancellable) {
            save(next)
            activate(host, storedRoute(next))
            // Startup also calls activate(), but already has its own LAN bootstrap.
            if (host == null) onStandardSelected()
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
        if (visible == active && poll?.isActive == true) return
        visible = active
        refresh()
    }

    fun retryStatus() {
        if (!visible || session == null || mutable.value.error == null) return
        mutable.update { it.copy(error = null) }
        refresh()
    }

    fun authorize(grant: SequenceGrant, enabled: Boolean) {
        mutable.update { current ->
            if (current.selected != grant.host || (enabled && current.status?.let { grant.steps.all(it::allows) } != true)) {
                return@update current.copy(receipt = Receipt.BLOCKED)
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
            val backoff = StudioBackoff()
            while (isActive && target === session) {
                try {
                    // A cancelled blocking HTTPS call can still be draining on the IO dispatcher.
                    val status = statusLock.withLock {
                        ensureActive()
                        target.api.status(target.token)
                    }
                    if (!isActive || !visible || target !== session) return@launch
                    mutable.update { it.copy(status = status, error = null) }
                    backoff.reset()
                    delay(3000L)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (!isActive || !visible || target !== session) return@launch
                    val reason = when {
                        e is StudioProtocolError || (e is StudioHttpError && e.code in listOf(404, 426)) -> "PROTOCOL"
                        e is StudioHttpError -> "HTTP ${e.code}"
                        e.isCertificateDateError() -> "TLS_DATE"
                        e is javax.net.ssl.SSLException -> "TLS"
                        else -> "OFFLINE"
                    }
                    mutable.update { it.copy(status = null, error = reason) }
                    if (reason == "PROTOCOL" || (e is StudioHttpError && e.code in listOf(401, 403))) return@launch
                    delay(backoff.nextDelayMs())
                }
            }
        }
    }

    suspend fun config(): ByteArray? {
        val target = requireNotNull(session)
        return target.api.config(target.token).also { check(session === target) }
    }

    suspend fun propose(host: StudioHost, revision: String?, bytes: ByteArray) {
        val target = requireNotNull(session)
        val status = requireNotNull(mutable.value.status)
        require(host == target.api.host && "profile_sync" in status.capabilities)
        if (revision != status.revision || status.proposal?.status == "pending") throw StudioHttpError(409)
        val proposed = target.api.propose(target.token, revision, bytes)
        if (session === target) {
            mutable.update { it.copy(proposedRevision = proposed) }
            refresh()
        }
    }

    override suspend fun dispatch(resolved: ResolvedAction): Result<Unit> {
        val body = LanActionJsonFactory.actionJsonOrNull(resolved)
            ?: return blocked()
        return send(JSONObject(body), resolved.platform)
    }

    internal fun blocked(reason: Receipt = Receipt.BLOCKED): Result<Unit> {
        mutable.update { it.copy(receipt = reason) }
        return Result.failure(DeliveryFailure(reason))
    }

    suspend fun send(action: JSONObject, platform: HostPlatform? = null): Result<Unit> {
        val target = session ?: return blocked()
        mutable.value.blockReason(action, platform)?.let { return blocked(it) }
        mutable.update { it.copy(receipt = Receipt.SENDING) }
        val receipt = try {
            target.api.action(target.token, action)
            Receipt.CONFIRMED
        } catch (e: CancellationException) {
            if (session === target) mutable.update { it.copy(receipt = Receipt.UNKNOWN) }
            throw e
        } catch (e: Exception) {
            receiptForFailure(e)
        }
        if (session === target) {
            mutable.update { it.copy(receipt = receipt) }
            if (receipt == Receipt.CONFIRMED && action.optString("type") in setOf("mixer_set", "obs_scene", "volume_set")) refresh()
        }
        return if (receipt == Receipt.CONFIRMED) Result.success(Unit)
        else Result.failure(DeliveryFailure(receipt))
    }
}

internal class DeliveryFailure(val receipt: Receipt) : IllegalStateException(receipt.name)
