package app.ledger.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.serializer
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A failed API call. [message] is the server's `detail` text when it sent one. */
class ApiException(val status: Int, message: String) : Exception(message)

/** Lets the API layer recover a session without knowing about screens or Google. */
interface SessionAuthority {
    /** The session expired: sign in again silently if possible. True if a new session is ready. */
    suspend fun renewSession(): Boolean

    /** The server wants a fresh Google confirmation (exports, backups, deleting data). */
    suspend fun confirmIdentity(): Boolean

    /** Renewal failed: drop the session and show sign-in. */
    fun sessionLost()
}

class Api(val baseUrl: String) {
    @Volatile var token: String? = null
    var authority: SessionAuthority? = null
    private val renewLock = Mutex()

    val http: OkHttpClient = OkHttpClient.Builder()
        // The Render free plan sleeps; the first request after a nap can take ~50 s.
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    // ── Typed helpers ────────────────────────────────────────────────────────
    suspend inline fun <reified T> get(path: String): T = decode(serializer(), request("GET", path))
    suspend inline fun <reified T> post(path: String, body: Any? = null): T =
        decode(serializer(), request("POST", path, jsonBody(body)))
    suspend inline fun <reified T> put(path: String, body: Any?): T =
        decode(serializer(), request("PUT", path, jsonBody(body)))
    suspend fun delete(path: String) { request("DELETE", path) }
    suspend fun json(path: String): JsonElement = parse(request("GET", path))
    suspend fun postJson(path: String, body: Any? = null): JsonElement = parse(request("POST", path, jsonBody(body)))

    suspend inline fun <reified T> upload(path: String, parts: MultipartBody): T =
        decode(serializer(), request("POST", path, parts))

    /** Raw bytes plus the server's suggested file name, for exports. */
    suspend fun download(path: String): Pair<ByteArray, String?> = withContext(Dispatchers.IO) {
        execute("GET", path, null) { response ->
            val name = response.header("content-disposition")
                ?.substringAfter("filename=", "")?.trim('"', ' ')?.ifBlank { null }
            response.body.bytes() to name
        }
    }

    fun <T> decode(serializer: KSerializer<T>, text: String): T = LedgerJson.decodeFromString(serializer, text)
    private fun parse(text: String): JsonElement =
        if (text.isBlank()) JsonObject(emptyMap()) else LedgerJson.parseToJsonElement(text)

    @Suppress("UNCHECKED_CAST")
    fun jsonBody(body: Any?): RequestBody? = when (body) {
        null -> null
        is JsonElement -> body.toString().toRequestBody(JSON)
        is String -> body.toRequestBody(JSON)
        else -> LedgerJson.encodeToString(
            LedgerJson.serializersModule.serializer(body::class.java) as KSerializer<Any>, body
        ).toRequestBody(JSON)
    }

    suspend fun request(method: String, path: String, body: RequestBody? = null): String =
        withContext(Dispatchers.IO) { execute(method, path, body) { it.body.string() } }

    /**
     * Sends a request, renewing the session once on 401 and asking for a fresh
     * Google confirmation once on 428, as the web app does.
     */
    private suspend fun <T> execute(method: String, path: String, body: RequestBody?, read: (Response) -> T): T {
        var renewed = false
        var confirmed = false
        while (true) {
            val response = call(method, path, body)
            response.use {
                when {
                    it.isSuccessful -> return read(it)
                    it.code == 401 && !renewed && authority != null && token != null -> {
                        renewed = true
                        if (!renewLock.withLock { authority?.renewSession() == true }) {
                            authority?.sessionLost()
                            throw ApiException(401, "Your session ended. Sign in again.")
                        }
                    }
                    it.code == 428 && !confirmed && authority != null -> {
                        confirmed = true
                        if (authority?.confirmIdentity() != true) {
                            throw ApiException(428, "Confirm it's you with Google to continue.")
                        }
                    }
                    else -> {
                        if (it.code == 401) authority?.sessionLost()
                        throw ApiException(it.code, errorMessage(it.code, it.body.string()))
                    }
                }
            }
        }
    }

    private suspend fun call(method: String, path: String, body: RequestBody?): Response {
        val builder = Request.Builder().url(baseUrl.trimEnd('/') + path)
            .header("Accept", "application/json")
        token?.let { builder.header("Authorization", "Bearer $it") }
        val requestBody = body ?: if (method == "POST" || method == "PUT") ByteArray(0).toRequestBody(JSON) else null
        builder.method(method, requestBody)
        return try {
            http.newCall(builder.build()).await()
        } catch (error: IOException) {
            throw ApiException(0, "Can't reach Ledger. Check your connection and try again.")
        }
    }

    /** Server-sent events from the advisor: each `data:` line, until `[DONE]`. */
    fun stream(path: String, body: Any): Flow<JsonElement> = callbackFlow {
        val request = Request.Builder().url(baseUrl.trimEnd('/') + path)
            .header("Accept", "text/event-stream")
            .apply { token?.let { header("Authorization", "Bearer $it") } }
            .post(jsonBody(body)!!)
            .build()
        val call = http.newCall(request)
        val response = try { call.execute() } catch (error: IOException) {
            close(ApiException(0, "Can't reach Ledger. Check your connection and try again."))
            return@callbackFlow
        }
        if (!response.isSuccessful) {
            val code = response.code
            val text = response.body.string()
            response.close()
            if (code == 401) authority?.sessionLost()
            close(ApiException(code, errorMessage(code, text)))
            return@callbackFlow
        }
        response.header("X-Conversation-Id")?.let { id ->
            send(kotlinx.serialization.json.buildJsonObject {
                put("type", JsonPrimitive("conversation")); put("id", JsonPrimitive(id))
            })
        }
        try {
            val source = response.body.source()
            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data: ")) continue
                val raw = line.removePrefix("data: ")
                if (raw == "[DONE]") break
                if (raw.startsWith("[ERROR]")) throw ApiException(500, raw.removePrefix("[ERROR]").trim().ifBlank { "The advisor couldn't answer." })
                val element = runCatching { LedgerJson.parseToJsonElement(raw) }.getOrElse { JsonPrimitive(raw) }
                send(element)
            }
            close()
        } catch (error: IOException) {
            close(ApiException(0, "The answer was cut off. Check your connection and ask again."))
        } finally {
            response.close()
        }
        awaitClose { call.cancel() }
    }.flowOn(Dispatchers.IO)

    companion object {
        val JSON = "application/json".toMediaType()

        fun errorMessage(code: Int, text: String): String {
            val detail = runCatching { LedgerJson.parseToJsonElement(text) as? JsonObject }.getOrNull()?.get("detail")
            val message = when (detail) {
                is JsonPrimitive -> detail.contentOrNull
                is kotlinx.serialization.json.JsonArray -> detail.firstOrNull()?.let { first ->
                    (first as? JsonObject)?.get("msg")?.jsonPrimitive?.contentOrNull
                }
                else -> null
            }
            return message ?: when (code) {
                413 -> "That file is too large."
                429 -> "Too many requests. Wait a minute and try again."
                in 500..599 -> "Ledger had a problem. Try again in a moment."
                else -> text.take(200).ifBlank { "Request failed ($code)." }
            }
        }
    }
}

private suspend fun Call.await(): Response = suspendCancellableCoroutine { continuation ->
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) = continuation.resume(response)
        override fun onFailure(call: Call, e: IOException) {
            if (!continuation.isCancelled) continuation.resumeWithException(e)
        }
    })
    continuation.invokeOnCancellation { runCatching { cancel() } }
}
