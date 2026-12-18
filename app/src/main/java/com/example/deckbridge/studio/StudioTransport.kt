package com.example.deckbridge.studio

import com.example.deckbridge.data.deck.DeckPackage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.security.cert.CertificateException
import java.security.cert.CertificateExpiredException
import java.security.cert.CertificateNotYetValidException
import java.security.cert.X509Certificate
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

internal fun Throwable.isCertificateDateError() = generateSequence(this) { it.cause }.take(12).any {
    it is CertificateNotYetValidException || it is CertificateExpiredException
}

data class StudioHost(val address: String, val port: Int, val fingerprint: String) {
    init {
        require(address.split('.').let { parts ->
            parts.size == 4 && parts.all { it.toIntOrNull() in 0..255 && it.toInt().toString() == it }
        })
        require(port in 1..65535 && fingerprint.matches(Regex("[a-f0-9]{64}")))
    }
}

class StudioInvitation(val host: StudioHost, val invite: String) {
    companion object {
        fun parse(raw: String): StudioInvitation {
            require(raw.length <= 2048)
            val uri = try {
                URI(raw.trim())
            } catch (_: java.net.URISyntaxException) {
                throw IllegalArgumentException("Invalid Studio invitation")
            }
            require(uri.scheme == "deckbridge" && uri.rawAuthority == "studio" && uri.rawPath == "" && uri.fragment == null)
            val pairs = requireNotNull(uri.rawQuery).split('&')
            val query = pairs.associate { it.substringBefore('=') to it.substringAfter('=') }
            require(pairs.size == 5 && query.keys == setOf("v", "h", "p", "fp", "invite"))
            if (query["v"] != "1") throw StudioProtocolError()
            val invite = query.getValue("invite")
            require(invite.matches(Regex("[a-zA-Z0-9_-]{16,512}")))
            return StudioInvitation(StudioHost(query.getValue("h"), query.getValue("p").toInt(), query.getValue("fp")), invite)
        }
    }
}

internal class PinnedTrust(private val host: StudioHost) : X509TrustManager {
    override fun getAcceptedIssuers() = emptyArray<X509Certificate>()
    override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) {
        throw CertificateException("Client certificates not supported")
    }
    override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
        val cert = chain.singleOrNull() ?: throw CertificateException("Expected one certificate")
        cert.checkValidity()
        if (cert.encoded.toByteString().sha256().hex() != host.fingerprint ||
            cert.subjectAlternativeNames?.any { it[0] == 7 && it[1] == host.address } != true
        ) throw CertificateException("Studio certificate mismatch")
        cert.verify(cert.publicKey)
    }
}

data class MixerChannel(val id: String, val label: String, val volume: Int, val muted: Boolean)
data class ObsSnapshot(val scene: String?, val scenes: List<String>, val recording: Boolean?, val streaming: Boolean?)
data class ConfigProposal(val revision: String, val status: String)

private val revisionPattern = Regex("[0-9a-f]{64}")

data class StudioStatus(
    val agentOs: String,
    val latencyMs: Long,
    val capabilities: Set<String>,
    val volume: Int?,
    val muted: Boolean?,
    val playback: String?,
    val activeApp: String?,
    val version: String?,
    val apps: Map<String, String>,
    val obs: Map<String, String>,
    val obsState: ObsSnapshot? = null,
    val mixer: List<MixerChannel> = emptyList(),
    val revision: String? = null,
    val proposal: ConfigProposal? = null,
) {
    val needsAgentUpdate: Boolean
        get() = version?.removePrefix("v")?.substringBefore('.')?.toIntOrNull()?.let { it < 2 } == true

    companion object {
        fun parse(body: JSONObject, host: StudioHost, latency: Long): StudioStatus {
            if (body.opt("protocol") != 1) throw StudioProtocolError()
            require(body.get("ok") == true && body.get("host_id") == host.fingerprint)
            val caps = body.getJSONArray("capabilities")
            val supported = List(caps.length()) { caps.getString(it) }.toSet()
            fun entries(key: String): Map<String, String> {
                val arr = body.optJSONArray(key) ?: return emptyMap()
                require(arr.length() <= 256)
                return (0 until arr.length()).associate {
                    val item = arr.getJSONObject(it)
                    val id = item.getString("id")
                    require(id.matches(Regex("[A-Za-z0-9_-]{1,64}")))
                    id to item.getString("label").take(100)
                }
            }
            val obs = body.optJSONObject("obs")?.takeIf { it.opt("connected") == true }?.let { state ->
                val scenes = state.getJSONArray("scenes")
                require(scenes.length() <= 256)
                ObsSnapshot(state.opt("scene") as? String, List(scenes.length()) { index ->
                    (scenes.get(index) as String).also { require(it.length in 1..256) }
                }.distinct(), state.opt("recording") as? Boolean, state.opt("streaming") as? Boolean)
            }
            val mixer = body.optJSONArray("mixer")?.let { channels ->
                require(channels.length() <= 128)
                List(channels.length()) { index ->
                    val channel = channels.getJSONObject(index)
                    MixerChannel((channel.get("id") as String).also { require(it.length in 1..256) },
                        (channel.get("label") as String).take(100), (channel.get("volume") as Int).also { require(it in 0..100) },
                        channel.get("muted") as Boolean)
                }.also { list -> require(list.distinctBy { it.id }.size == list.size) }
            }.orEmpty()
            val revision = if (body.isNull("config_revision")) null else
                (body.get("config_revision") as String).also { require(revisionPattern.matches(it)) }
            val proposal = body.optJSONObject("config_proposal")?.let { item ->
                ConfigProposal(item.getString("revision").also { require(revisionPattern.matches(it)) },
                    item.getString("status").also { require(it in setOf("pending", "accepted", "rejected", "conflict")) })
            }
            return StudioStatus(
                body.getString("agent_os").also { require(it == "windows" || it == "darwin") },
                latency, supported, (body.opt("volume") as? Int)?.takeIf { it in 0..100 },
                body.opt("muted") as? Boolean,
                (body.opt("playback") as? String)?.takeIf { it in setOf("playing", "paused", "stopped") },
                (body.opt("active_app") as? String)?.takeIf { "active_app" in supported && it.isNotBlank() },
                body.opt("agent_version") as? String, entries("apps"), entries("obs_hotkeys"),
                obs, mixer, revision, proposal,
            )
        }
    }
}

class StudioHttpError(val code: Int) : IOException("HTTP $code")
class StudioProtocolError : IOException("Studio protocol")
internal class AgentRejected : IOException("Agent rejected action")

internal class StudioTransport(val host: StudioHost) {
    private val trust = PinnedTrust(host)
    private val client = OkHttpClient.Builder()
        .sslSocketFactory(SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }.socketFactory, trust)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .callTimeout(8, TimeUnit.SECONDS).connectTimeout(4, TimeUnit.SECONDS).build()
    private val base = HttpUrl.Builder().scheme("https").host(host.address).port(host.port)
        .addPathSegments("studio/v1/").build()

    private suspend fun request(path: String, token: String? = null, json: JSONObject? = null): ByteArray? =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(requireNotNull(base.resolve(path)))
            if (token != null) request.header("Authorization", "Bearer $token")
            if (json != null) {
                val bytes = json.toString().toByteArray()
                request.post(object : RequestBody() {
                    override fun isOneShot() = true
                    override fun contentType() = "application/json; charset=utf-8".toMediaType()
                    override fun contentLength() = bytes.size.toLong()
                    override fun writeTo(sink: BufferedSink) { sink.write(bytes) }
                })
            }
            client.newCall(request.build()).execute().use {
                val fetching = path == "config" && json == null
                if (fetching && it.code == 204) return@withContext null
                val expected = if (path == "config" && json != null) 202 else 200
                if (it.code != expected) throw StudioHttpError(it.code)
                val bytes = DeckPackage.read(requireNotNull(it.body).byteStream(), if (fetching) DeckPackage.LIMIT else 65536)
                if (fetching) it.header("ETag")?.let { tag ->
                    require(tag == "\"${bytes.toByteString().sha256().hex()}\"")
                }
                bytes
            }
        }

    suspend fun pair(invite: String, deviceId: String): String {
        val body = JSONObject().put("invite", invite).put("mobile_device_id", deviceId)
            .put("mobile_display_name", "DeckBridge Android")
        val reply = JSONObject(String(requireNotNull(request("pair", json = body)), Charsets.UTF_8))
        require(reply.get("ok") == true && reply.get("host_id") == host.fingerprint)
        return reply.getString("token").also { require(it.matches(Regex("[a-zA-Z0-9_-]{16,512}"))) }
    }

    suspend fun status(token: String): StudioStatus {
        val start = System.nanoTime()
        val reply = JSONObject(String(requireNotNull(request("status", token)), Charsets.UTF_8))
        return StudioStatus.parse(reply, host, (System.nanoTime() - start) / 1_000_000)
    }

    suspend fun config(token: String) = request("config", token)

    suspend fun propose(token: String, revision: String?, bytes: ByteArray): String {
        require(revision == null || revisionPattern.matches(revision))
        val profile = withContext(Dispatchers.Default) {
            JSONObject(String(DeckPackage.encode(DeckPackage.decode(bytes)), Charsets.UTF_8))
        }
        val payload = JSONObject().put("base_revision", revision ?: JSONObject.NULL).put("profile", profile)
        val reply = JSONObject(String(requireNotNull(request("config", token, payload)), Charsets.UTF_8))
        require(reply.get("ok") == true && reply.get("pending") == true)
        return reply.getString("revision").also { require(revisionPattern.matches(it)) }
    }

    suspend fun action(token: String, action: JSONObject) {
        val id = UUID.randomUUID().toString()
        val body = JSONObject().put("id", id).put("action", action)
        val reply = JSONObject(String(requireNotNull(request("action", token, body)), Charsets.UTF_8))
        check(reply.get("id") == id)
        if (reply.get("ok") == false) throw AgentRejected()
        check(reply.get("ok") == true)
    }
}
