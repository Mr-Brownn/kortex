package io.kortex.providers.gemini

import io.kortex.core.Kortex
import io.kortex.llm.ChatMessage
import io.kortex.llm.LLM
import io.kortex.llm.LLMResult
import io.kortex.llm.TokenUsage
import io.kortex.providers.streaming.KortexHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Google Gemini provider via REST API.
 */
class GeminiProvider(
    private val config: GeminiConfig,
) : LLM {
    constructor(block: GeminiConfig.() -> Unit) : this(GeminiConfig().apply(block))

    override val modelId: String get() = config.model

    private val client = KortexHttpClient.instance
    private val json = Json { ignoreUnknownKeys = true }
    private val MEDIA_JSON = "application/json; charset=utf-8".toMediaType()

    private fun baseUrl(stream: Boolean): String {
        val endpoint = if (stream) "streamGenerateContent" else "generateContent"
        return "https://generativelanguage.googleapis.com/v1beta/models/${config.model}:$endpoint?key=${config.apiKey}"
    }

    override suspend fun generate(prompt: String) = chat(listOf(ChatMessage.User(prompt)))

    override suspend fun chat(messages: List<ChatMessage>): LLMResult {
        val body = buildBody(messages)
        val request = Request.Builder()
            .url(baseUrl(stream = false))
            .post(body.toRequestBody(MEDIA_JSON))
            .header("Content-Type", "application/json")
            .header("User-Agent", Kortex.USER_AGENT)
            .build()

        return withContext(Dispatchers.IO) {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) error("Gemini error ${resp.code}: ${resp.body?.string()}")
                val j = json.parseToJsonElement(resp.body!!.string()).jsonObject
                val text = j["candidates"]?.jsonArray?.firstOrNull()
                    ?.jsonObject?.get("content")?.jsonObject?.get("parts")
                    ?.jsonArray?.firstOrNull()?.jsonObject?.get("text")?.jsonPrimitive?.content ?: ""
                LLMResult(text = text, model = config.model)
            }
        }
    }

    override fun streamChat(messages: List<ChatMessage>): Flow<String> = flow {
        // Gemini streaming returns newline-delimited JSON objects
        val body = buildBody(messages)
        val request = Request.Builder()
            .url(baseUrl(stream = true))
            .post(body.toRequestBody(MEDIA_JSON))
            .header("Content-Type", "application/json")
            .build()

        withContext(Dispatchers.IO) {
            client.newCall(request).execute().use { resp ->
                resp.body?.source()?.let { source ->
                    while (!source.exhausted()) {
                        val line = source.readUtf8Line() ?: break
                        if (line.startsWith("{")) {
                            runCatching {
                                val j = Json.parseToJsonElement(line).jsonObject
                                j["candidates"]?.jsonArray?.firstOrNull()
                                    ?.jsonObject?.get("content")?.jsonObject?.get("parts")
                                    ?.jsonArray?.firstOrNull()?.jsonObject?.get("text")?.jsonPrimitive?.content
                            }.getOrNull()?.let { emit(it) }
                        }
                    }
                }
            }
        }
    }

    private fun buildBody(messages: List<ChatMessage>): String {
        return buildJsonObject {
            putJsonObject("generationConfig") {
                put("temperature", config.temperature)
                put("maxOutputTokens", config.maxTokens)
            }
            putJsonArray("contents") {
                messages.filter { it !is ChatMessage.System }.forEach { msg ->
                    addJsonObject {
                        put("role", if (msg is ChatMessage.User) "user" else "model")
                        putJsonArray("parts") {
                            addJsonObject { put("text", msg.content) }
                        }
                    }
                }
            }
            messages.filterIsInstance<ChatMessage.System>().firstOrNull()?.let { sys ->
                putJsonObject("systemInstruction") {
                    putJsonArray("parts") {
                        addJsonObject { put("text", sys.content) }
                    }
                }
            }
        }.toString()
    }
}

class GeminiConfig {
    var apiKey: String = ""
    var model: String = GeminiModels.GEMINI_2_5_FLASH
    var maxTokens: Int = 8192
    var temperature: Double = 0.7
}
