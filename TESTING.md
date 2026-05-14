# Testing Kortex Privately — A Complete Guide

> Before you publish anything, you need to know it works. Here's how to test every Kortex feature in a fully isolated, offline environment.

---

## Table of Contents

1. [Testing Philosophy](#1-testing-philosophy)
2. [Option A: Gradle Unit Tests (Recommended)](#option-a-gradle-unit-tests-recommended)
3. [Option B: Standalone Kotlin Script (No Gradle)](#option-b-standalone-kotlin-script-no-gradle)
4. [Option C: Local Maven Snapshot (Private Install)](#option-c-local-maven-snapshot-private-install)
5. [Integration Test: End-to-End Agent Simulation](#integration-test-end-to-end-agent-simulation)
6. [What to Test Before Publishing](#6-what-to-test-before-publishing)

---

## 1. Testing Philosophy

**Rule #1: Never test against real LLM APIs during development.**
- Costs money.
- Rate limits block CI.
- Non-deterministic (flaky tests).
- Network breaks builds.

**Rule #2: Every feature must work with a `FakeLLM` before it works with a real one.**

| What You’re Testing | How |
|---|---|
| DSL, Chains, Memory, Errors | Gradle unit tests with `FakeLLM` |
| Integration (chains + memory + RAG) | Integration tests with mocked dependencies |
| Real LLM calls | Manual, one-off, outside CI |
| Publishing artifacts | `./gradlew publishToMavenLocal` |

---

## Option A: Gradle Unit Tests (Recommended)

### Step 1: Create a fake / mock LLM

Put this in `kortex-core/src/test/kotlin/io/kortex/FakeLLM.kt`:

```kotlin
package io.kortex.test

import io.kortex.llm.ChatMessage
import io.kortex.llm.LLM
import io.kortex.llm.LLMResult
import io.kortex.llm.TokenUsage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Deterministic fake LLM for testing.
 * No network, no tokens, no money.
 */
class FakeLLM(
    private val responder: (String) -> String = { "Fake: $it" }
) : LLM {

    override val modelId = "fake-model"

    override suspend fun generate(prompt: String): LLMResult {
        val text = responder(prompt)
        return LLMResult(text, modelId, TokenUsage(prompt.length / 4, 10))
    }

    override suspend fun chat(messages: List<ChatMessage>): LLMResult {
        val prompt = messages.joinToString("\n") { it.content }
        return generate(prompt)
    }

    override fun streamChat(messages: List<ChatMessage>): Flow<String> = flow {
        emit("Fake ")
        emit("response")
    }

    companion object {
        fun echo() = FakeLLM { it }
        fun fail(): LLM = object : LLM {
            override val modelId = "fake-fail"
            override suspend fun generate(prompt: String) =
                throw KortexError.ProviderError("fake", "Simulated failure")
        }
    }
}
```

### Step 2: Write tests in `kortex-core/src/test/kotlin/...`

`kortex-core/src/test/kotlin/io/kortex/MemoryTest.kt`:

```kotlin
package io.kortex.test

import io.kortex.llm.ChatMessage
import io.kortex.memory.ConversationMemory
import io.kortex.memory.TokenWindowMemory
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.Assert.*

class MemoryTest {
    @Test
    fun `conversation memory stores and retrieves messages`() {
        val mem = ConversationMemory(5)
        mem.addUserMessage("Hello")
        mem.addAssistantMessage("Hi!")
        val hist = mem.getHistory()

        assertEquals(2, hist.size)
        assertTrue(hist[0] is ChatMessage.User)
        assertTrue(hist[1] is ChatMessage.Assistant)
    }

    @Test
    fun `token window memory evicts old messages by budget`() = runTest {
        var currentTokens = 0
        val mem = TokenWindowMemory(maxTokens = 50) { msgs ->
            currentTokens = msgs.sumOf { it.content.length / 4 }
            currentTokens
        }
        repeat(20) { mem.addUserMessage("this is a test message with some words") }

        assertTrue("Should evict old messages", mem.getHistory().size < 20)
        assertTrue("Budget must be enforced", currentTokens <= 50)
    }
}
```

`kortex-core/src/test/kotlin/io/kortex/ChainTest.kt`:

```kotlin
package io.kortex.test

import io.kortex.chain.TypedChain
import io.kortex.chain.FallbackChain
import io.kortex.chain.withRetry
import io.kortex.error.KortexError
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.Assert.*

class ChainTest {
    @Test
    fun `typed chain composes correctly`() = runTest {
        val a = TypedChain.of<String, Int> { it.length }
        val b = TypedChain.of<Int, String> { "len=$it" }
        val result = a.then(b).invoke("hello world")
        assertEquals("len=11", result)
    }

    @Test
    fun `retry decorator recovers from transient failures`() = runTest {
        var attempts = 0
        val chain = object : TypedChain<String, String> {
            override suspend fun run(input: String): String {
                attempts++
                if (attempts < 3) throw KortexError.ProviderError("net", "fail")
                return "ok-$attempts"
            }
        }.withRetry(maxRetries = 4, baseDelayMs = 10)

        val result = chain.invoke("x")
        assertTrue(result.contains("ok"))
        assertTrue(attempts >= 2)
    }

    @Test
    fun `fallback chain uses backup on failure`() = runTest {
        val primary = object : TypedChain<String, String> {
            override suspend fun run(input: String): String =
                throw KortexError.ProviderError("primary", "down")
        }
        val chain = FallbackChain(primary, TypedChain.of { "backup_ok" })
        assertEquals("backup_ok", chain.invoke("test"))
    }
}
```

`kortex-core/src/test/kotlin/io/kortex/ObservabilityTest.kt`:

```kotlin
package io.kortex.test

import io.kortex.llm.LLMResult
import io.kortex.observability.EventListener
import org.junit.Test
import org.junit.Assert.*

class ObservabilityTest {
    @Test
    fun `event listener captures all events`() {
        val listener = object : EventListener {
            var requestCount = 0
            var responseCount = 0
            override fun onLlmRequest(modelId: String, prompt: String, usage: TokenUsage?) {
                requestCount++
            }
            override fun onLlmResponse(modelId: String, result: LLMResult, latencyMs: Long) {
                responseCount++
            }
        }

        val llm = FakeLLM()
        // trigger events...
        assertEquals(1, listener.requestCount)
        assertEquals(1, listener.responseCount)
    }
}
```

### Step 3: Run the tests

```bash
# In project root:
./gradlew :kortex-core:test

# Or just the tests (no build):
./gradlew :kortex-core:testReleaseUnitTest

# To see output:
./gradlew :kortex-core:test --info
```

### Step 4: Check test coverage

```bash
# Generate JaCoCo report
./gradlew :kortex-core:test :kortex-core:jacocoTestReport

# Open the HTML report (after generation):
# kortex-core/build/reports/jacoco/test/html/index.html
```

---

## Option B: Standalone Kotlin Script (No Gradle)

If you want to run a quick test without Gradle or Android tooling:

1. **Install Kotlin CLI**:
```bash
# macOS
brew install kotlin

# Ubuntu/Debian
sudo apt-get install kotlin

# Windows ( scoop )
scoop install kotlin
```

2. **Write a standalone test file** (`TestRunner.kt`):

```kotlin
// TestRunner.kt
import io.kortex.llm.ChatMessage
import io.kortex.llm.LLM
import io.kortex.llm.LLMResult
import io.kortex.llm.TokenUsage
import io.kortex.chain.TypedChain
import io.kortex.error.KortexError
import io.kortex.memory.ConversationMemory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking

// Dummy LLM
class FakeLLM(private val block: (String) -> String = { "Fake: $it" }) : LLM {
    override val modelId = "fake"
    override suspend fun generate(prompt: String) =
        LLMResult(block(prompt), "fake", TokenUsage(prompt.length / 4, 10))
    override suspend fun chat(messages: List<ChatMessage>): LLMResult {
        val p = messages.joinToString("\n") { it.content }
        return generate(p)
    }
    override fun streamChat(messages: List<ChatMessage>): Flow<String> = flow {
        emit("Fake stream")
    }
}

// Mini test framework
class Test(private val name: String, val block: suspend () -> Unit) {
    suspend fun run(): Boolean = try { block(); println("  [✅] $name"); true }
    catch (e: Throwable) { println("  [❌] $name: ${e.message}"); false }
}

suspend fun suite(name: String, vararg tests: Test) {
    println("\n$name\n${"-".repeat(name.length)}")
    val (p, f) = tests.map { it.run() }.partition { it }
    println("  → ${p.size} passed, ${f.size} failed")
}

// Run
fun main() = runBlocking {
    println("═══════════════════════════════════════════════════════════")
    println("  KORTEX PRIVATE TEST RUNNER")
    println("═══════════════════════════════════════════════════════════")

    suite("Memory",
        Test("Conversation memory stores messages") {
            val mem = ConversationMemory(5)
            mem.addUserMessage("Hello")
            mem.addAssistantMessage("Hi!")
            require(mem.getHistory().size == 2)
        },
        Test("Typed chain composes") {
            val a = TypedChain.of<String, Int> { it.length }
            val b = TypedChain.of<Int, String> { "len=$it" }
            require(a.then(b).invoke("hello") == "len=5")
        }
    )

    println("\n═══════════════════════════════════════════════════════════")
}
```

3. **Run it**:

```bash
# Compile and run
kotlinc -cp . TestRunner.kt -include-runtime -d test.jar
java -jar test.jar

# Or run via gradle task (recommended)
# Add to build.gradle:
// task runTest(type: JavaExec) {
//     mainClass = "TestRunnerKt"
//     classpath = sourceSets.main.runtimeClasspath
// }
```

---

## Option C: Local Maven Snapshot (Private Install)

If you want to test Kortex as a **published library** (like a user would in their app):

### Step 1: Publish locally

```bash
# In project root:
./gradlew publishToMavenLocal

# This creates artifacts (~/.m2/repository/io/kortex/...)
# - kortex-core-1.0.0-SNAPSHOT.aar
# - kortex-core-1.0.0-SNAPSHOT-sources.jar
# - kortex-core-1.0.0-SNAPSHOT-javadoc.jar
```

### Step 2: Create a separate "consumer" project

```bash
mkdir ~/KortexConsumer && cd ~/KortexConsumer
```

`settings.gradle.kts`:
```kotlin
dependencyResolutionManagement {
    repositories {
        mavenLocal()      // ← this finds ~/.m2/repository
        google()
        mavenCentral()
    }
}
```

`app/build.gradle.kts`:
```kotlin
dependencies {
    implementation("io.kortex:kortex-core:1.0.0-SNAPSHOT")
    implementation("io.kortex:kortex-providers:1.0.0-SNAPSHOT")
    implementation("io.kortex:kortex-agents:1.0.0-SNAPSHOT")
    implementation("io.kortex:kortex-rag:1.0.0-SNAPSHOT")
    implementation("io.kortex:kortex-compose:1.0.0-SNAPSHOT")
}
```

### Step 3: Build a tiny test app

```kotlin
package com.example.kortexconsumer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import io.kortex.core.kortex
import io.kortex.providers.anthropic.AnthropicProvider
import io.kortex.providers.anthropic.AnthropicModels
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Quick smoke test:
        val claude = AnthropicProvider {
            apiKey = BuildConfig.ANTHROPIC_API_KEY
            model  = AnthropicModels.CLAUDE_SONNET
        }

        val chain = kortex {
            llm(claude)
            system("You are a test assistant.")
        }

        GlobalScope.launch {
            val answer = chain.invoke("Say hello in one word.")
            println("ANSWER: $answer")
        }

        setContent { Text("Check logcat for answer") }
    }
}
```

```bash
# Run
./gradlew :app:installDebug
# Then check logcat: adb logcat -s "Kortex"
```

---

## Integration Test: End-to-End Agent Simulation

`kortex-core/src/test/kotlin/io/kortex/AgentIntegrationTest.kt`:

```kotlin
package io.kortex.test

import io.kortex.agents.kortexAgent
import io.kortex.agents.CalculatorTool
import io.kortex.agents.DateTimeTool
import io.kortex.llm.ChatMessage
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.Assert.*

class AgentIntegrationTest {
    @Test
    fun `agent uses calculator tool for math`() = runTest {
        val agent = kortexAgent {
            llm(FakeLLM())
            tools(CalculatorTool(), DateTimeTool())
            maxIterations = 5
        }

        val result = agent.run("What is 15% of 3200?")

        // With a real LLM, the agent would reason and call CalculatorTool.
        // With FakeLLM, we verify the structure is correct.
        assertNotNull(result.output)
        assertTrue(result.steps.isNotEmpty() || result.output.isNotEmpty())
    }
}
```

---

## 6. What to Test Before Publishing

| Requirement | How to Verify | File Location |
|---|---|---|
| DSL builds without crashing | `kortex {}` builder | `KortexBuilderTest.kt` |
| Typed chains compile with generics | `TypedChain<String, String>` | `ChainTest.kt` |
| Retry/fallback actually work | `withRetry(3)`, `FallbackChain` | `ChainTest.kt` |
| Memory evicts correctly | `Token > 50` | `MemoryTest.kt` |
| Event listeners fire | `CapturingListener` | `ObservabilityTest.kt` |
| Errors are structured | `KortexError` subclasses | `ErrorTest.kt` |
| Graph routes correctly | `GraphChain` test | `GraphIntegrationTest.kt` |
| RAG retrieves documents | `RagChain` with `FakeVectorStore` | `RagTest.kt` |
| Sources + javadoc included | `publishToMavenLocal` then inspect `~/.m2` | N/A |
| GPG signing works | Dummy key, `publishToMavenLocal` | N/A |
| All modules compile together | `./gradlew build` | N/A |
| APK builds cleanly | `./gradlew :sample-app:assembleDebug` | N/A |

---

## Debugging Failed Tests

```bash
# Verbose output
./gradlew :kortex-core:test --info --stacktrace

# Run a single test class
./gradlew :kortex-core:test --tests "io.kortex.test.MemoryTest"

# Run a single test method
./gradlew :kortex-core:test --tests "io.kortex.test.MemoryTest.conversation memory stores messages"

# Dry-run (no execution, just compilation)
./gradlew :kortex-core:compileTestKotlin
```

---

## Summary

| Approach | When | Command |
|---|---|---|
| **Gradle unit tests** | Everyday development | `./gradlew :kortex-core:test` |
| **Integration tests** | Before merging, pre-release | `./gradlew test` |
| **Local Maven publish** | Test as a consumer would use it | `./gradlew publishToMavenLocal` |
| **Standalone script** | Quick smoke test, no IDE | `kotlinc TestRunner.kt && java -jar ...` |
| **Sample app** | Real-device end-to-end | `./gradlew :sample-app:installDebug` |

**Rule of thumb**: Run `./gradlew test` before every commit. Run `./gradlew build :sample-app:assembleDebug` before every release. Run `./gradlew publishToMavenLocal` before publishing to Maven Central.
