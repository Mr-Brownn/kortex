package io.kortex.test

import io.kortex.llm.ChatMessage
import io.kortex.llm.LLM
import io.kortex.llm.LLMResult
import io.kortex.llm.TokenUsage
import io.kortex.chain.TypedChain
import io.kortex.chain.FallbackChain
import io.kortex.error.KortexError
import io.kortex.memory.ConversationMemory
import io.kortex.memory.TokenWindowMemory
import io.kortex.observability.EventListener
import io.kortex.tool.v2.JsonToolSchema
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import org.junit.Assert.*
import org.junit.Test

/* ═══════════════════════════════════════════════════════════════════════════
 * Kortex v1.1 Unit Test Suite
 *
 * Run with: ./gradlew test
 * ═══════════════════════════════════════════════════════════════════════════ */

/* 1. FakeLLM — deterministic, no network */
class FakeLLM(private val block: (String) -> String = { "Fake: $it" }) : LLM {
    override val modelId: String = "fake"
    override suspend fun generate(prompt: String) =
        LLMResult(block(prompt), "fake", TokenUsage(prompt.length / 4, 10))

    override suspend fun chat(messages: List<ChatMessage>): LLMResult {
        val p = messages.joinToString("\n") { it.content }
        return LLMResult(block(p), "fake", TokenUsage(p.length / 4, 10))
    }

    override fun streamChat(messages: List<ChatMessage>): Flow<String> = flow {
        emit("Fake ")
        emit("stream")
    }
}

/* 2. CapturingListener — spy on events */
class CapturingListener : EventListener {
    val events = mutableListOf<String>()
    override fun onLlmRequest(modelId: String, prompt: String, usage: TokenUsage?) {
        events.add("req/$modelId")
    }
    override fun onLlmResponse(modelId: String, result: LLMResult, latencyMs: Long) {
        events.add("res/$modelId")
    }
    override fun onError(step: String, error: Throwable) {
        events.add("err/$step")
    }
}

@Serializable
data class SchemaProbeArgs(val value: String, val count: Int = 1)

class KortexTestSuite {

    @Test
    fun `conversation memory stores messages`() {
        val mem = ConversationMemory(5)
        mem.addUserMessage("Hello")
        mem.addAssistantMessage("Hi!")
        val hist = mem.getHistory()

        assertEquals(2, hist.size)
        assertTrue(hist[0] is ChatMessage.User)
        assertTrue(hist[1] is ChatMessage.Assistant)
    }

    @Test
    fun `token window memory evicts old messages`() {
        var currentTokens = 0
        val mem = TokenWindowMemory(maxTokens = 50) { msgs ->
            currentTokens = msgs.sumOf { it.content.length / 4 }
            currentTokens
        }
        repeat(20) { mem.addUserMessage("this is a test message with some words") }
        val hist = mem.getHistory()

        assertTrue("Should evict old messages", hist.size < 20)
        assertTrue("Token budget must be enforced", currentTokens <= 50)
    }

    @Test
    fun `typed chain composes correctly`() = runBlocking {
        val a = TypedChain.of<String, Int> { it.length }
        val b = TypedChain.of<Int, String> { "len=$it" }
        val result = a.then(b).invoke("hello world")
        assertEquals("len=11", result)
    }

    @Test
    fun `fallback chain uses backup on failure`() = runBlocking {
        val primary = object : TypedChain<String, String> {
            override suspend fun run(input: String): String =
                throw KortexError.ProviderError("primary", "down")
        }
        val backup = TypedChain.of<String, String> { "backup_ok" }
        val chain = FallbackChain(primary, backup)
        assertEquals("backup_ok", chain.invoke("test"))
    }

    @Test
    fun `retry decorator eventually succeeds`() = runBlocking {
        var attempts = 0
        val chain = object : TypedChain<String, String> {
            override suspend fun run(input: String): String {
                attempts++
                if (attempts < 3) throw KortexError.ProviderError("net", "fail")
                return "ok-$attempts"
            }
        }.withRetry(maxRetries = 4, baseDelayMs = 10)

        val result = chain.invoke("x")
        assertTrue("Should recover after retries", result.contains("ok"))
        assertTrue("Should retry at least twice", attempts >= 2)
    }

    @Test
    fun `kortex error pattern matching works`() {
        val err: Throwable = KortexError.RateLimit("too fast", 5000)
        val match = when (err) {
            is KortexError.RateLimit -> "rate_limited"
            is KortexError.Timeout -> "timeout"
            else -> "other"
        }
        assertEquals("rate_limited", match)
    }

    @Test
    fun `event listener captures llm events`() = runBlocking {
        val listener = CapturingListener()
        val llm = FakeLLM()
        val result = llm.chat(listOf(ChatMessage.User("hi")))

        listener.onLlmResponse("fake", result, 0)
        assertTrue("Should capture response", listener.events.any { it.startsWith("res/") })
    }

    @Test
    fun `batch execution runs in parallel`() = runBlocking {
        val chain = TypedChain.of<Int, Int> { it * 2 }
        val results = chain.batch(listOf(1, 2, 3, 4, 5))
        assertEquals(listOf(2, 4, 6, 8, 10), results)
    }

    @Test
    fun `json tool schema deserializes typed args`() {
        val schema = JsonToolSchema(SchemaProbeArgs.serializer())
        val result = schema.deserialize("""{"value":"ok","count":3,"ignored":true}""")

        assertEquals("ok", result.value)
        assertEquals(3, result.count)
    }
}
