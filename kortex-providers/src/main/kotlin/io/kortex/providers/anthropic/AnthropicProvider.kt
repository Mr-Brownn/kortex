package io.kortex.providers.anthropic

import io.kortex.core.Kortex
import io.kortex.llm.ChatMessage
import io.kortex.llm.LLM
import io.kortex.llm.LLMResult
import io.kortex.llm.TokenUsage
import io.kortex.providers.streaming.KortexHttpClient
import io.kortex.providers.streaming.SseChannelListener
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.sse.EventSources

/**
 * Anthropic Claude provider.
 *
 * ```kotlin
 * val claude = AnthropicProvider {
 *     apiKey    = "sk-ant-..."
 *     model     = AnthropicModels.CLAUDE_SONNET
 *     maxTokens = 8192
 * }
 * ```
 */
class AnthropicProvider(
    private val config: AnthropicConfig,
) : LLM {

    constructor(block: AnthropicConfig.() -> Unit) : this(AnthropicConfig().apply(block))

    override val modelId: String get() = config.model

    private val client = KortexHttpClient.instance
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private companion object {
        const val BASE_URL = "https://api.anthropic.com/v1/messages"
        const val API_VERSION = "2023-06-01"
        val MEDIA_JSON = "application/json; charset=utf-8".toMediaType()
    }

    override suspend fun generate(prompt: String): LLMResult =
        chat(listOf(ChatMessage.User(prompt)))

    override suspend fun chat(messages: List<ChatMessage>): LLMResult {
        val body = buildRequestBody(messages, stream = false)
        val request = buildRequest(body)

        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val err = response.body?.string() ?: "Unknown error"
                    error("Anthropic API error ${response.code}: $err")
                }
                val responseJson = json.parseToJsonElement(response.body!!.string()).jsonObject
                val text = responseJson["content"]
                    ?.jsonArray?.firstOrNull()
                    ?.jsonObject?.get("text")?.jsonPrimitive?.content ?: ""
                val usage = responseJson["usage"]?.jsonObject
                LLMResult(
                    text  = text,
                    model = config.model,
                    usage = TokenUsage(
                        promptTokens     = usage?.get("input_tokens")?.jsonPrimitive?.int ?: 0,
                        completionTokens = usage?.get("output_tokens")?.jsonPrimitive?.int ?: 0,
                    )
                )
            }
        }
    }

    override fun streamChat(messages: List<ChatMessage>): Flow<String> = callbackFlow {
        val body = buildRequestBody(messages, stream = true)
        val request = buildRequest(body)

        val listener = SseChannelListener(this) { data ->
            runCatching {
                val j = Json.parseToJsonElement(data).jsonObject
                val type = j["type"]?.jsonPrimitive?.content
                if (type == "content_block_delta") {
                    j["delta"]?.jsonObject?.get("text")?.jsonPrimitive?.content
                } else null
            }.getOrNull()
        }

        val eventSource = EventSources.createFactory(client)
            .newEventSource(request, listener)

        awaitClose { eventSource.cancel() }
    }

    private fun buildRequestBody(messages: List<ChatMessage>, stream: Boolean): String {
        val systemMsg = messages.filterIsInstance<ChatMessage.System>().firstOrNull()?.content
        val chatMsgs = messages.filter { it !is ChatMessage.System }

        return buildJsonObject {
            put("model", config.model)
            put("max_tokens", config.maxTokens)
            put("temperature", config.temperature)
            put("stream", stream)
            systemMsg?.let { put("system", it) }
            putJsonArray("messages") {
                chatMsgs.forEach { msg ->
                    addJsonObject {
                        put("role", msg.role())
                        put("content", msg.content)
                    }
                }
            }
        }.toString()
    }

    private fun buildRequest(jsonBody: String): Request =
        Request.Builder()
            .url(BASE_URL)
            .post(jsonBody.toRequestBody(MEDIA_JSON))
            .header("x-api-key", config.apiKey)
            .header("anthropic-version", API_VERSION)
            .header("Content-Type", "application/json")
            .header("User-Agent", Kortex.USER_AGENT)
            .build()
}

class AnthropicConfig {
    var apiKey: String = ""
    var model: String = AnthropicModels.CLAUDE_SONNET
    var maxTokens: Int = 8192
    var temperature: Double = 0.7
}
