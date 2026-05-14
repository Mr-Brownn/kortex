package io.kortex.providers.openai

import io.kortex.core.Kortex
import io.kortex.llm.ChatMessage
import io.kortex.llm.LLMResult
import io.kortex.llm.TokenUsage
import io.kortex.llm.ToolCallingLLM
import io.kortex.providers.streaming.KortexHttpClient
import io.kortex.providers.streaming.SseChannelListener
import io.kortex.tool.ToolCall
import io.kortex.tool.ToolSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.sse.EventSources

class OpenAIProvider(
    private val config: OpenAIConfig,
) : ToolCallingLLM {
    constructor(block: OpenAIConfig.() -> Unit) : this(OpenAIConfig().apply(block))

    override val modelId: String get() = config.model

    private val client = KortexHttpClient.instance
    private val json = Json { ignoreUnknownKeys = true }
    private val MEDIA_JSON = "application/json; charset=utf-8".toMediaType()

    override suspend fun generate(prompt: String) = chat(listOf(ChatMessage.User(prompt)))

    override suspend fun chat(messages: List<ChatMessage>): LLMResult =
        chatInternal(messages, tools = emptyList(), toolChoice = "auto")

    override suspend fun chatWithTools(
        messages: List<ChatMessage>,
        tools: List<ToolSpec>,
        toolChoice: String,
    ): LLMResult = chatInternal(messages, tools, toolChoice)

    private suspend fun chatInternal(
        messages: List<ChatMessage>,
        tools: List<ToolSpec>,
        toolChoice: String,
    ): LLMResult {
        val body = buildBody(messages, stream = false, tools = tools, toolChoice = toolChoice)
        val request = buildRequest(body, stream = false)

        return withContext(Dispatchers.IO) {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) error("OpenAI error ${resp.code}: ${resp.body?.string()}")
                val j = json.parseToJsonElement(resp.body!!.string()).jsonObject
                val choice = j["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                val message = choice?.get("message")?.jsonObject
                val text = message?.get("content")?.jsonPrimitive?.contentOrNull ?: ""
                val finish = choice?.get("finish_reason")?.jsonPrimitive?.contentOrNull
                val toolCalls = message?.get("tool_calls")?.jsonArray?.map { el ->
                    val o = el.jsonObject
                    val fn = o["function"]?.jsonObject
                    ToolCall(
                        id = o["id"]?.jsonPrimitive?.content ?: "",
                        name = fn?.get("name")?.jsonPrimitive?.content ?: "",
                        argumentsJson = fn?.get("arguments")?.jsonPrimitive?.content ?: "{}",
                    )
                } ?: emptyList()
                val usage = j["usage"]?.jsonObject
                LLMResult(
                    text         = text,
                    model        = config.model,
                    usage        = TokenUsage(
                        promptTokens     = usage?.get("prompt_tokens")?.jsonPrimitive?.int ?: 0,
                        completionTokens = usage?.get("completion_tokens")?.jsonPrimitive?.int ?: 0,
                    ),
                    finishReason = finish,
                    toolCalls    = toolCalls,
                )
            }
        }
    }

    override fun streamChat(messages: List<ChatMessage>): Flow<String> = callbackFlow {
        val request = buildRequest(
            buildBody(messages, stream = true, tools = emptyList(), toolChoice = "auto"),
            stream = true,
        )
        val listener = SseChannelListener(this) { data ->
            runCatching {
                Json.parseToJsonElement(data).jsonObject["choices"]
                    ?.jsonArray?.firstOrNull()
                    ?.jsonObject?.get("delta")?.jsonObject?.get("content")?.jsonPrimitive?.content
            }.getOrNull()
        }
        val es = EventSources.createFactory(client).newEventSource(request, listener)
        awaitClose { es.cancel() }
    }

    private fun buildBody(
        messages: List<ChatMessage>,
        stream: Boolean,
        tools: List<ToolSpec> = emptyList(),
        toolChoice: String = "auto",
    ) = buildJsonObject {
        put("model", config.model)
        put("max_tokens", config.maxTokens)
        put("temperature", config.temperature)
        put("stream", stream)
        putJsonArray("messages") {
            messages.forEach { msg ->
                addJsonObject {
                    put("role", msg.role())
                    put("content", msg.content)
                    if (msg is ChatMessage.Tool) put("tool_call_id", msg.toolCallId)
                    if (msg is ChatMessage.Assistant && msg.toolCalls.isNotEmpty()) {
                        putJsonArray("tool_calls") {
                            msg.toolCalls.forEach { tc ->
                                addJsonObject {
                                    put("id", tc.id)
                                    put("type", "function")
                                    putJsonObject("function") {
                                        put("name", tc.name)
                                        put("arguments", tc.argumentsJson)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (tools.isNotEmpty()) {
            putJsonArray("tools") {
                tools.forEach { tool ->
                    addJsonObject {
                        put("type", "function")
                        putJsonObject("function") {
                            put("name", tool.name)
                            put("description", tool.description)
                            put("parameters", tool.parameters.toJson())
                        }
                    }
                }
            }
            put("tool_choice", toolChoice)
        }
    }.toString()

    private fun buildRequest(body: String, stream: Boolean): Request {
        val url = config.baseUrl.trimEnd('/') + "/chat/completions"
        return Request.Builder()
            .url(url)
            .post(body.toRequestBody(MEDIA_JSON))
            .header("Authorization", "Bearer ${config.apiKey}")
            .header("Content-Type", "application/json")
            .header("User-Agent", Kortex.USER_AGENT)
            .apply { if (stream) header("Accept", "text/event-stream") }
            .build()
    }
}

class OpenAIConfig {
    var apiKey: String = ""
    var model: String = OpenAIModels.GPT_5_5
    var maxTokens: Int = 4096
    var temperature: Double = 0.7
    var baseUrl: String = "https://api.openai.com/v1"
}
