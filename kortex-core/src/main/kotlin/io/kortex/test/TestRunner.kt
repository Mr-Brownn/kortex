package io.kortex.test

import io.kortex.core.Kortex
import io.kortex.llm.ChatMessage
import io.kortex.llm.LLM
import io.kortex.llm.LLMResult
import io.kortex.llm.TokenUsage
import io.kortex.chain.Chain
import io.kortex.chain.TypedChain
import io.kortex.chain.FallbackChain
import io.kortex.error.KortexError
import io.kortex.memory.ConversationMemory
import io.kortex.memory.SummaryMemory
import io.kortex.memory.TokenWindowMemory
import io.kortex.observability.ConsoleEventListener
import io.kortex.observability.EventListener
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking

/**
 * Test utilities and mock implementations for validating
 * all Kortex v1.1 features in a deterministic, offline environment.
 */

/* ═══════════════════════════════════════════════════════════════════════════
 * 1. Mock LLM — deterministic, no network calls
 * ═══════════════════════════════════════════════════════════════════════════ */

class FakeLLM(
    private val block: (String) -> String = { "Fake response for: $it" }
) : LLM {
    override val modelId: String = "fake-model"
    override suspend fun generate(prompt: String): LLMResult =
        LLMResult(block(prompt), modelId, TokenUsage(prompt.length / 4, 10))

    override suspend fun chat(messages: List<ChatMessage>): LLMResult {
        val prompt = messages.joinToString("\n") { it.content }
        return LLMResult(block(prompt), modelId, TokenUsage(prompt.length / 4, 10))
    }

    override fun streamChat(messages: List<ChatMessage>): Flow<String> = flow {
        emit("Fake ")
        emit("streaming ")
        emit("response")
    }

    /** Convenience: change behavior mid-test */
    companion object {
        fun echo(): FakeLLM = FakeLLM { it }
        fun errorAfter(n: Int): LLM = object : LLM by echo() {
            private var calls = 0
            override suspend fun chat(messages: List<ChatMessage>): LLMResult {
                calls++
                if (calls > n) throw KortexError.ProviderError("fake", "Simulated failure")
                return echo().chat(messages)
            }
        }
    }
}

/* ═══════════════════════════════════════════════════════════════════════════
 * 2. Mock Event Listener — capture every event for assertions
 * ═══════════════════════════════════════════════════════════════════════════ */

class CapturingListener : EventListener {
    data class Event(val type: String, val modelId: String, val data: String)
    private val events = mutableListOf<Event>()
    val allEvents: List<Event> get() = events.toList()

    override fun onLlmRequest(modelId: String, prompt: String, usage: TokenUsage?) {
        events.add(Event("request", modelId, prompt.take(50)))
    }
    override fun onLlmResponse(modelId: String, result: LLMResult, latencyMs: Long) {
        events.add(Event("response", modelId, result.text.take(50)))
    }
    override fun onError(step: String, error: Throwable) {
        events.add(Event("error", "system", "${step}: ${error.message}"))
    }
    fun clear() = events.clear()
}

/* ═══════════════════════════════════════════════════════════════════════════
 * 3. Assert helpers
 * ═══════════════════════════════════════════════════════════════════════════ */

object Assert {
    inline fun <T> that(actual: T, message: String = ""): T {
        if (actual == null || (actual is String && actual.isEmpty())) {
            throw AssertionError("FAILED: ${message}. Actual: $actual")
        }
        return actual
    }
    fun trueThat(condition: Boolean, message: String) {
        if (!condition) throw AssertionError("FAILED: $message")
    }
}

/* ═══════════════════════════════════════════════════════════════════════════
 * 4. Test Runner
 * ═══════════════════════════════════════════════════════════════════════════ */

fun main() = runBlocking {
    println("════════════════════════════════════════════════════════════")
    println("  KORTEX v1.1 PRIVATE TEST SUITE")
    println("════════════════════════════════════════════════════════════")

    var passed = 0
    var failed = 0

    /* ── TEST 1: Basic chain ─────────────────────────────────────────── */
    runCatching {
        val llm = FakeLLM.echo()
        val memory = ConversationMemory(5)
        memory.addUserMessage("Hello")
        memory.addAssistantMessage("Hi!")
        val hist = memory.getHistory()

        Assert.trueThat(hist.size == 2, "Memory stores messages")
        Assert.trueThat(hist[0] is ChatMessage.User, "First message is User")
        println("  [✅] TEST 1: Basic chain & memory")
        passed++
    }.onFailure { println("  [❌] TEST 1: $it"); failed++ }

    /* ── TEST 2: Retry & fallback ────────────────────────────────────── */
    runCatching {
        val llm = FakeLLM.errorAfter(2) // fails on 3rd call
        val chain = object : TypedChain<String, String> {
            private var calls = 0
            override suspend fun run(input: String): String {
                calls++
                if (calls < 3) throw KortexError.ProviderError("fake", "Retry me")
                return "Success after $calls attempts"
            }
        }
        val withRetry = chain.withRetry(maxRetries = 4, baseDelayMs = 50)
        val result = withRetry.invoke("test")
        Assert.trueThat(result.contains("Success"), "Retry eventually succeeds")
        println("  [✅] TEST 2: Retry & fallback")
        passed++
    }.onFailure { println("  [❌] TEST 2: $it"); failed++ }

    /* ── TEST 3: Token-window memory ─────────────────────────────────── */
    runCatching {
        var tokens = 0
        val mem = TokenWindowMemory(maxTokens = 100) { msgs ->
            tokens = msgs.sumOf { it.content.length / 4 }
            tokens
        }
        repeat(10) { mem.addUserMessage("Hello world this is a test") }
        val hist = mem.getHistory()
        Assert.trueThat(hist.size < 10, "Token window evicts old messages")
        Assert.trueThat(tokens <= 100, "Token budget enforced")
        println("  [✅] TEST 3: Token-window memory")
        passed++
    }.onFailure { println("  [❌] TEST 3: $it"); failed++ }

    /* ── TEST 4: Event listener capture ──────────────────────────────── */
    runCatching {
        val listener = CapturingListener()
        val llm = FakeLLM.echo()
        val result = llm.chat(listOf(ChatMessage.User("hello")))

        listener.onLlmResponse("fake-model", result, 123)
        Assert.trueThat(listener.allEvents.any { it.type == "response" },
            "Event listener captured LLM response")
        println("  [✅] TEST 4: Event listener capture")
        passed++
    }.onFailure { println("  [❌] TEST 4: $it"); failed++ }

    /* ── TEST 5: Fallback chain ──────────────────────────────────────── */
    runCatching {
        val primary = object : TypedChain<String, String> {
            override suspend fun run(input: String): String = throw KortexError.ProviderError("primary", "down")
        }
        val backup = TypedChain.of<String, String> { "backup_result" }
        val fallback = FallbackChain(primary, backup)
        val result = fallback.invoke("test")
        Assert.trueThat(result == "backup_result", "Fallback chain yields backup result")
        println("  [✅] TEST 5: Fallback chain")
        passed++
    }.onFailure { println("  [❌] TEST 5: $it"); failed++ }

    /* ── TEST 6: Structured error pattern-matching ───────────────────── */
    runCatching {
        val err: KortexError = KortexError.RateLimit("Too fast", 5000)
        val match = when (err) {
            is KortexError.RateLimit -> "rate_limited"
            is KortexError.Timeout -> "timeout"
            else -> "other"
        }
        Assert.trueThat(match == "rate_limited", "When-expression matches RateLimit")
        println("  [✅] TEST 6: Structured error pattern-matching")
        passed++
    }.onFailure { println("  [❌] TEST 6: $it"); failed++ }

    /* ── TEST 7: TypedChain composition ─────────────────────────────── */
    runCatching {
        val a = TypedChain.of<String, Int> { it.length }
        val b = TypedChain.of<Int, String> { "len=$it" }
        val c = a.then(b)
        val result = c.invoke("hello world")
        Assert.trueThat(result == "len=11", "TypedChain composition works")
        println("  [✅] TEST 7: TypedChain composition")
        passed++
    }.onFailure { println("  [❌] TEST 7: $it"); failed++ }

    /* ── RESULTS ───────────────────────────────────────────────────── */
    println("\n════════════════════════════════════════════════════════════")
    println("  RESULTS: $passed passed, $failed failed")
    println("════════════════════════════════════════════════════════════")
    if (failed > 0) System.exit(1)
}
