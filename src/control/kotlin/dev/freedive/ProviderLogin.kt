package dev.freedive

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.core.net.toUri
import org.json.JSONObject
import java.math.BigInteger
import java.net.URL
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.RSAPublicKeySpec
import java.util.Base64
import java.util.UUID
import javax.net.ssl.HttpsURLConnection

private const val ISSUER = "https://auth.openai.com"
private const val TOKEN = "$ISSUER/api/accounts/oauth/token"
private const val RESOURCE = "https://api.openai.com/v1"
private const val PLAN_SCOPE = "chatgpt.tokens.use.direct"
private const val DYNAMIC = "dynamic_agent_client"
private const val MAX_BYTES = 128 * 1024

private fun encode(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
private fun random() = encode(ByteArray(32).also { SecureRandom().nextBytes(it) })
private fun digest(value: String) = encode(MessageDigest.getInstance("SHA-256").digest(value.toByteArray()))
private fun form(vararg params: Pair<String, String>) = params.joinToString("&") { (name, value) ->
    "$name=" + URLEncoder.encode(value, "UTF-8")
}

private fun https(endpoint: String, body: String? = null, json: Boolean = false): String {
    val connection = URL(endpoint).openConnection() as HttpsURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        connection.connectTimeout = 8000
        connection.readTimeout = 12000
        connection.setRequestProperty("Accept", "application/json")
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type",
                if (json) "application/json" else "application/x-www-form-urlencoded")
            val bytes = body.toByteArray()
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }
        }
        if (connection.responseCode != 200) throw ProviderFailure(connection.providerError(account = true))
        return connection.inputStream.use { input ->
            val bytes = input.boundedBytes(MAX_BYTES) ?: throw ProviderFailure(PlannerError.HTTP)
            bytes.decodeToString(throwOnInvalidSequence = true)
        }
    } finally {
        connection.disconnect()
    }
}

private fun JSONObject.required(name: String): String =
    requireNotNull(opt(name) as? String).also { require(it.isNotBlank()) }

internal fun verifyIdentity(jwt: String, keys: JSONObject, client: String, nonce: String): String {
    val parts = jwt.split('.')
    require(parts.size == 3)
    fun decode(value: String) = Base64.getUrlDecoder().decode(value)
    val header = checkedObject(decode(parts[0]).decodeToString(throwOnInvalidSequence = true))
    require(header.required("alg") == "RS256")
    val kid = header.required("kid")
    val jwks = keys.getJSONArray("keys")
    val key = (0 until jwks.length()).map { jwks.getJSONObject(it) }.single { it.optString("kid") == kid }
    require(key.required("kty") == "RSA" && key.optString("use", "sig") == "sig")
    val spec = RSAPublicKeySpec(BigInteger(1, decode(key.required("n"))), BigInteger(1, decode(key.required("e"))))
    val verifier = Signature.getInstance("SHA256withRSA")
    verifier.initVerify(KeyFactory.getInstance("RSA").generatePublic(spec))
    verifier.update("${parts[0]}.${parts[1]}".toByteArray())
    require(verifier.verify(decode(parts[2])))
    val claims = checkedObject(decode(parts[1]).decodeToString(throwOnInvalidSequence = true))
    require(claims.required("iss") == ISSUER && claims.required("nonce") == nonce)
    val audience = claims.optJSONArray("aud")
    if (audience == null) require(claims.required("aud") == client)
    else {
        require((0 until audience.length()).any { audience.get(it) == client })
        if (audience.length() > 1) require(claims.required("azp") == client)
    }
    require(!claims.has("azp") || claims.required("azp") == client)
    val now = System.currentTimeMillis() / 1000
    require(claims.getLong("exp") > now && claims.optLong("nbf") <= now)
    return digest(claims.required("sub"))
}

internal class PlanPermissionMissing : RuntimeException()

// Credentials live only in the selected session. A registration is not a bearer token.
internal class ProviderAccount private constructor(
    val provider: ModelProvider,
    private var access: String,
    private val client: String = "",
    private var refresh: String = "",
    private var expires: Long = Long.MAX_VALUE
) {
    companion object {
        fun openRouter(key: String) = ProviderAccount(ModelProvider.OPENROUTER, key)

        fun chatGpt(client: String, reply: JSONObject): ProviderAccount {
            val account = ProviderAccount(ModelProvider.CHATGPT, "", client)
            account.update(reply)
            return account
        }
    }

    private fun update(reply: JSONObject) {
        if (PLAN_SCOPE !in reply.required("scope").split(' ')) throw PlanPermissionMissing()
        require(reply.required("token_type").equals("Bearer", true))
        val token = reply.required("access_token")
        val replacement = if (reply.has("refresh_token")) reply.required("refresh_token") else refresh
        val lifetime = reply.getLong("expires_in")
        require(lifetime in 1..86400)
        expires = System.currentTimeMillis() / 1000 + lifetime
        access = token
        refresh = replacement
    }

    @Synchronized fun bearer(
        requestToken: (String, String) -> String = { endpoint, body -> https(endpoint, body) }
    ): String {
        if (access.isBlank()) throw ProviderFailure(PlannerError.SIGN_IN)
        if (System.currentTimeMillis() / 1000 + 30 >= expires) {
            try {
                if (refresh.isBlank()) throw ProviderFailure(PlannerError.SIGN_IN)
                update(checkedObject(requestToken(TOKEN, form("grant_type" to "refresh_token", "refresh_token" to refresh,
                    "client_id" to client, "resource" to RESOURCE))))
            } catch (failure: ProviderFailure) {
                if (failure.reason == PlannerError.SIGN_IN) clear()
                throw failure
            } catch (failure: PlanPermissionMissing) {
                clear()
                throw failure
            } catch (_: org.json.JSONException) {
                throw ProviderFailure(PlannerError.HTTP)
            } catch (_: IllegalArgumentException) {
                throw ProviderFailure(PlannerError.HTTP)
            }
        }
        return access.also { require(it.length <= 16384 && it.all { c -> c in '!'..'~' }) }
    }

    private fun clear() {
        access = ""
        refresh = ""
    }

    @Synchronized fun signOut() {
        val old = refresh
        clear()
        if (old.isNotBlank()) {
            https("$ISSUER/api/accounts/oauth/revoke",
                form("token" to old, "token_type_hint" to "refresh_token", "client_id" to client))
        }
    }
}

internal class ProviderLogin(val provider: ModelProvider, context: Context, newAccount: Boolean = false) {
    private val store = context.getSharedPreferences("model_registration", Context.MODE_PRIVATE)
    private val knownClient = store.getString("client", null)
    private val previous = if (newAccount) null else store.getString("pending_client", null) ?: knownClient
    private val verifier = random()
    private val nonce = random()
    private var registration: Pair<String, String>? = null
    val state = random()

    fun rememberRegistration() {
        val (client, subject) = registration ?: return
        store.edit {
            remove("pending_client")
            putString("client", client)
            putString("subject_hash", subject)
        }
    }

    fun authorize(callback: String): Uri {
        val common = arrayOf("state" to state, "code_challenge" to digest(verifier), "code_challenge_method" to "S256")
        val url = when (provider) {
            ModelProvider.OPENROUTER -> "https://openrouter.ai/auth?" +
                form(*common, "callback_url" to callback, "key_label" to "Freedive", "expiration" to "1-hour")
            ModelProvider.CHATGPT -> {
                val host = store.getString("host", null) ?: "urn:uuid:${UUID.randomUUID()}".also {
                    store.edit(commit = true) { putString("host", it) }
                }
                "$ISSUER/api/accounts/authorize?" + form(*common,
                    "response_type" to "code", "redirect_uri" to callback, "nonce" to nonce,
                    "scope" to "openid profile email offline_access resource.invoke $PLAN_SCOPE",
                    "client_id" to (previous ?: DYNAMIC), "resource" to RESOURCE, "ext_agent_host_id" to host
                ) + if (previous == null) "&agent_name_hint=Freedive" else ""
            }
            else -> error("Unsupported provider")
        }
        return url.toUri()
    }

    internal fun issuedClient(result: LoginCode): String {
        require(provider == ModelProvider.CHATGPT)
        val client = requireNotNull(result.client ?: previous)
        require(client != DYNAMIC && (previous == null || client == previous))
        // Reuse an issued registration even if the code exchange fails or expires.
        if (previous == null) store.edit(commit = true) { putString("pending_client", client) }
        return client
    }

    fun exchange(callback: String, result: LoginCode): ProviderAccount {
        if (provider == ModelProvider.OPENROUTER) {
            val body = JSONObject().put("code", result.code).put("code_verifier", verifier)
                .put("code_challenge_method", "S256")
            val reply = https("https://openrouter.ai/api/v1/auth/keys", body.toString(), json = true)
            return ProviderAccount.openRouter(checkedObject(reply).required("key"))
        }
        val client = issuedClient(result)
        val reply = checkedObject(https(TOKEN, form("grant_type" to "authorization_code",
            "code" to result.code, "code_verifier" to verifier, "client_id" to client,
            "redirect_uri" to callback, "resource" to RESOURCE)))
        val jwks = checkedObject(https("$ISSUER/.well-known/jwks.json"))
        val identity = verifyIdentity(reply.required("id_token"), jwks, client, nonce)
        if (knownClient == client) require(store.getString("subject_hash", null) == identity)
        val account = ProviderAccount.chatGpt(client, reply)
        registration = client to identity
        return account
    }
}
