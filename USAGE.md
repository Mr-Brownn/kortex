# Kortex SDK Usage Guide

> From basic chains to advanced RAG, memory, and graph orchestration.

---

## Table of Contents

1. [Getting Started](#1-getting-started)
2. [Basic Chains](#2-basic-chains)
3. [Type-Safe Generic Chains](#3-type-safe-generic-chains)
4. [Memory](#4-memory)
5. [Agents with Tools](#5-agents-with-tools)
6. [RAG](#6-rag)
7. [Advanced RAG](#7-advanced-rag)
8. [Retries, Fallbacks, and Resilience](#8-retries-fallbacks-and-resilience)
9. [Observability](#9-observability)
10. [Graph Orchestration](#10-graph-orchestration)
11. [Prompt Templates](#11-prompt-templates)
12. [Android Compose UI](#12-android-compose-ui)

---

## 1. Getting Started

### Installation

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        maven { url = uri("https://jitpack.io") }
        mavenCentral() // or OSSRH staging
    }
}

// app/build.gradle.kts
dependencies {
    implementation("io.kortex:kortex-core:1.0.0-SNAPSHOT")
    implementation("io.kortex:kortex-providers:1.0.0-SNAPSHOT")
    implementation("io.kortex:kortex-agents:1.0.0-SNAPSHOT")    // optional
    implementation("io.kortex:kortex-rag:1.0.0-SNAPSHOT")       // optional
    implementation("io.kortex:kortex-compose:1.0.0-SNAPSHOT")   // optional
    implementation("io.kortex:kortex-local:1.0.0-SNAPSHOT")     // optional — ONNX local models
}
```

### Quick Start

```kotlin
import io.kortex.core.kortex
import io.kortex.providers.anthropic.AnthropicProvider
import io.kortex.providers.anthropic.AnthropicModels

// 1. Create a provider
val claude = AnthropicProvider {
    apiKey = "sk-ant-..."
    model  = AnthropicModels.CLAUDE_SONNET
}

// 2. Build a chain
val chain = kortex {
    llm(claude)
    system("You are a concise assistant.")
}

// 3. Invoke
val answer = chain.invoke("What is XAUUSD?")
println(answer) // "XAUUSD is the trading symbol for gold against the US Dollar..."

// 4. Stream (Compose UI)
chain.stream("Tell me about gold trading").collect { chunk ->
    print(chunk) // prints tokens as they arrive
}
```

---

## 2. Basic Chains

### Simple Chain with Prompt Template

```kotlin
val translator = kortex {
    llm(claude)
    system("You are a helpful translator.")
    prompt("Translate the following from English to French:\n\nEnglish: {input}\n\nFrench:")
}

val result = translator.invoke("Hello, how are you?")
```

### Sequential Chains (Pipeline)

```kotlin
val extractKeywords = kortex {
    llm(claude)
    prompt("Extract 3 keywords from:\n\n{input}\n\nReturn as comma-separated list.")
}

val summarize = kortex {
    llm(claude)
    prompt("Summarize the following:\n\n{input}")
}

// Compose with the pipe operator (LCEL-style)
val pipeline = extractKeywords pipe summarize

val output = pipeline.invoke("The stock market rallied today after...")
```

### Router Chain

```kotlin
import io.kortex.chain.RouterChain

val codeChain = kortex { /* ... */ }
val generalChain = kortex { /* ... */ }

val router = kortex {
    llm(claude)
    // RouterChain is a built-in chain type
}
```

---

## 3. Type-Safe Generic Chains

> **New in v1.1** — Compile-time type safety for chain composition.

### TypedChain API

```kotlin
import io.kortex.chain.TypedChain

// Define a typed chain: String → Int (word count)
val wordCount = TypedChain.of<String, Int> { text ->
    text.split(\" \\n).size
}

// Compose: String → Int → String (format result)
val formattedOutput = wordCount
    .then(TypedChain.of<Int, String> { count -> "$count words" })

val result = formattedOutput.invoke(\"Hello world\") // \"2 words\"
```

### Built-in Utility Methods

```kotlin
// Retry with exponential backoff (3 retries, starting at 200ms)
val reliable = wordCount.withRetry(maxRetries = 3, baseDelayMs = 200)

// Fallback on failure
val safe = reliable.fallbackWith(TypedChain.of { -1 }) // Returns -1 on error

// Batch execution (parallel)
suspend fun processBatch(texts: List<String>): List<Int> =
    wordCount.batch(texts)

// Compose chains
interface ExtractCity : TypedChain<String, String>
interface FetchWeather : TypedChain<String, String>
interface FormatForecast : TypedChain<String, String>

val fullPipeline: TypedChain<String, String> =
    extractCity
        .then(fetchWeather)
        .then(formatForecast)
        .withRetry(3)
```

---

## 4. Memory

### In-Memory Conversation History

```kotlin
val chat = kortex {
    llm(claude)
    memory { conversation(maxMessages = 50) }
    system("You are a helpful assistant.")
}
```

### Token-Window Memory (Budget by Tokens, Not Messages)

```kotlin
import io.kortex.memory.TokenWindowMemory

val chat = kortex {
    llm(claude)
    memory {
        tokenWindow(maxTokens = 4096) { messages ->
            // Provide your own tokenizer or heuristic
            messages.sumOf { it.content.length / 4 }
        }
    }
}
```

### Summarizing Memory (Compress Old Messages with LLM)

```kotlin
val chat = kortex {
    llm(claude)
    memory {
        summarizing(llm = claude, recentCount = 10)
    }
}
// Old messages are automatically summarized after each turn
```

### Vector-Lookup Memory (Semantic Search History)

```kotlin
import io.kortex.rag.memory.vectorLookup

val chat = kortex {
    llm(claude)
    memory {
        vectorLookup(
            vectorStore = vectorStore,
            maxHistory  = 10
        )
    }
}
// Retrieves most relevant past turns for each new query
```

### Entity-Extraction Memory

```kotlin
val chat = kortex {
    llm(claude)
    memory {
        entityExtraction(llm = claude)
    }
}
// Automatically extracts "Apple → Company", "Steve Jobs → Person"
```

---

## 5. Agents with Tools

```kotlin
import io.kortex.agents.kortexAgent

val agent = kortexAgent {
    llm(claude)
    tools(
        CalculatorTool(),
        DateTimeTool(),
        WebSearchTool(),
        ClipboardTool(context),
        BatteryTool(context),
    )
    maxIterations = 8
    verbose = true
}

val result = agent.run("What is 15% of 3200, and what day is it today?")
println(result.output)
result.steps.forEach { step ->
    println("${step.action} → ${step.observation}")
}
```

### Custom Tool

```kotlin
import io.kortex.tool.Tool
import io.kortex.tool.ToolResult

class MyCustomTool : Tool() {
    override val name = \"MyTool\"
    override val description = \"Does something useful.\"

    override suspend fun execute(input: String): ToolResult {
        // Implement tool logic
        return success(\"Result: $input\")
    }
}
```

---

## 6. RAG

### Basic RAG

```kotlin
import io.kortex.rag.RagChain

// Set up
val embeddings = OpenAIEmbeddings(apiKey = \"...\")
val store      = RoomVectorStore(context, embeddings)

// Index documents
val docs   = DocumentLoader.fromDirectory(dir)
val chunks = RecursiveTextSplitter(chunkSize = 800).splitAll(docs)
store.addDocuments(chunks)

// Query
val rag    = RagChain(llm = claude, vectorStore = store, k = 4)
val answer = rag.invoke(\"What is the refund policy?\")
```

---

## 7. Advanced RAG

### Metadata Filters

```kotlin
import io.kortex.rag.vectorstore.MetadataFilter

val results = store.similaritySearch(
    query  = \"refund\",
    k      = 5,
    filter = MetadataFilter.and(
        MetadataFilter.eq(\"source\", \"refund_policy.pdf\"),
        MetadataFilter.contains(\"section\", \"general\"))
)
```

### Multi-Query RAG

```kotlin
import io.kortex.rag.vectorstore.MultiQueryVectorStore

val multiStore = MultiQueryVectorStore(store, llm = claude)
val results    = multiStore.similaritySearch(\"refund policy\", k = 4)
// → Generates 3 paraphrased versions automatically, fuses top results
```

### Parent-Child Retrieval

```kotlin
import io.kortex.rag.vectorstore.ParentChildVectorStore

val pcStore = ParentChildVectorStore(store)
pcStore.addParentDocuments(myDocuments)

// Searches on small child chunks, returns full parent docs
val results = pcStore.similaritySearch(\"refund policy\", k = 4)
```

### Reranking

```kotlin
import io.kortex.rag.vectorstore.KeywordReranker

val reranker = KeywordReranker() // lightweight
val reranked = reranker.rerank(query, candidates)
```

---

## 8. Retries, Fallbacks, and Resilience

### Retry with Exponential Backoff

```kotlin
val chat = kortex {
    llm(claude)
    retry(count = 3, baseDelayMs = 200)
    // Fails after 3 retries: 200ms, 400ms, 800ms
}
```

### Fallback LLM Provider

```kotlin
val chat = kortex {
    llm(claude)           // primary
    fallback { llm(gemini) } // used if claude fails
}
```

### Structured Error Handling

```kotlin
import io.kortex.error.KortexError
import io.kortex.error.withKortexError

fun processQuery(query: String): Result<String> = withKortexError {
    chain.invoke(query)
}

// Usage:
when (val result = processQuery(\"hello\")) {
    is Result.Success -> println(result.value)
    is Result.Failure -> when (val ex = result.exceptionOrNull()) {
        is KortexError.RateLimit   -> println(\"Too fast! Retry after ${ex.retryAfterMillis}ms\")
        is KortexError.Timeout     -> println(\"Request timed out\")
        is KortexError.Parsing     -> println(\"Failed to parse response\")
        is KortexError.ProviderError -> println(\"Provider: ${ex.provider}\")
        else                         -> println(\"Unknown error: ${ex.message}\")
    }
}
```

---

## 9. Observability

### Console Event Listener (Built-in)

```kotlin
val chat = kortex {
    llm(claude)
    withConsoleEvents()   // Prints all events to logcat
}
```

### Custom Event Listener

```kotlin
import io.kortex.observability.EventListener
import io.kortex.llm.LLMResult
import io.kortex.llm.TokenUsage
import io.kortex.tool.ToolSpec

class MyAnalyticsListener : EventListener {
    override fun onLlmRequest(modelId: String, prompt: String, usage: TokenUsage?) {
        Analytics.track(\"llm_request\", mapOf(\"model\" to modelId, \"prompt_length\" to prompt.length))
    }
    override fun onLlmResponse(modelId: String, result: LLMResult, latencyMs: Long) {
        Analytics.track(\"llm_response\", mapOf(\"model\" to modelId, \"latency\" to latencyMs))
    }
    override fun onToolStart(tool: ToolSpec, input: String) {
        Analytics.track(\"tool_start\", mapOf(\"tool\" to tool.name, \"input\" to input))
    }
    override fun onError(step: String, error: Throwable) {
        Analytics.track(\"error\", mapOf(\"step\" to step, \"message\" to (error.message ?: \"\")))
    }
    // ... other methods
}

// Usage:
val chat = kortex {
    llm(claude)
    onEvents(MyAnalyticsListener())
}
```

---

## 10. Graph Orchestration (LangGraph-Style)

> **New in v1.1** — Complex multi-node workflows with conditional routing.

```kotlin
import io.kortex.graph.graph
import io.kortex.graph.END

// Define a state-machine graph
val graph = graph<String, String> {
    startAt(\"classify\")

    // Node 1: Classify user intent
    node(\"classify\") { state ->
        val input = state.getString(\"__input__\") ?: \"\"
        val response = claude.chat(listOf(
            ChatMessage.System(\"Classify the intent. Respond ONLY with: support, sales, or general\"),
            ChatMessage.User(input)
        )).text.trim().lowercase()

        val next = when (response) {
            \"support\" -> \"support_agent\"
            \"sales\" -> \"sales_agent\"
            else -> \"general_agent\"
        }
        state.set(\"intent\", response)
        state.set(\"__next__\", next)
        state
    }

    // Node 2: Support agent
    node(\"support_agent\") { state ->
        val input = state.getString(\"__input__\") ?: \"\"\
        val result = supportAgentChain.run(input)
        state.set(\"__output__\", result)
        state.set(\"__next__\", END)
        state
    }

    // Node 3: Sales agent
    node(\"sales_agent\") { state ->
        val input = state.getString(\"__input__\") ?: \"\"\
        val result = salesAgentChain.run(input)
        state.set(\"__output__\", result)
        state.set(\"__next__\", END)
        state
    }

    // Node 4: General agent
    node(\"general_agent\") { state ->
        val input = state.getString(\"__input__\") ?: \"\"\
        val result = generalChain.run(input)
        state.set(\"__output__\", result)
        state.set(\"__next__\", END)
        state
    }
}

// Execute the graph
val result = graph.run(\"I need help with my order\")
println(result) // \"I see, let me help you with your order...\"
```

---

## 11. Prompt Templates

### Hot-Swappable Templates

```kotlin
import io.kortex.prompt.TemplateEngine

// From a file (auto-reloads on change!)
val template = TemplateEngine.fromFile(File(context.filesDir, \"prompts/my_prompt.template\"))

val rendered = template.render(mapOf(
    \"user_name\" to \"Alice\",
    \"language\" to \"French\"
))
```

### Programmatic Template Creation

```kotlin
val template = TemplateEngine.fromString(\"Hi {name}, welcome to {platform}!\")
val rendered = template.render(mapOf(\"name\" to \"Alice\", \"platform\" to \"Kortex\"))
```

---

## 12. Android Compose UI

### Drop-in Chat Screen

```kotlin
@Composable
fun MyChatScreen() {
    val chain = remember {
        kortex {
            llm(claude)
            memory { conversation(maxMessages = 50) }
            system(\"You are a helpful assistant.\")
        }
    }

    val viewModel = remember { ChatViewModel(chain) }

    KortexChatScreen(
        viewModel = viewModel,
        title = \"My AI App\",
        userBubbleColor     = MaterialTheme.colorScheme.primary,
        assistantBubbleColor = MaterialTheme.colorScheme.surfaceVariant,
    )
}
```

### Streaming Text Composable

```kotlin
@Composable
fun StreamingResponse(prompt: String) {
    val chain = kortex { llm(claude) }
    val flow = remember { chain.stream(prompt) }

    StreamingTextWithCursor(flow = flow)
}
```

### Agent Status UI

```kotlin
@Composable
fun MyAgentScreen(agent: AgentExecutor) {
    val state by agent.state.collectAsState()
    AgentStatusView(state = state)
}
```

---

## Full Working Examples

### Example 1: Smart Customer Support Bot

```kotlin
class CustomerSupportBot(private val context: Context) {
    private val embeddings = OpenAIEmbeddings(apiKey = \"...\")
    private val vectorStore = RoomVectorStore(context, embeddings)

    private val claude = AnthropicProvider { /* ... */ }
    private val gemini = GeminiProvider { /* ... */ }

    val bot = kortexAgent {
        llm(claude)
        fallback { llm(gemini) }
        retry(count = 3, baseDelayMs = 500)

        memory {
            summarizing(llm = claude, recentCount = 15)
        }

        tools(
            WebSearchTool(),
            CalculatorTool(),
            DateTimeTool(),
            ClipboardTool(context),
        )

        onEvents(CustomerSupportAnalytics())
    }

    private val ragWithReranking = runBlocking {
        val store = ParentChildVectorStore(vectorStore)
        store.addParentDocuments(loadKnowledgeBase())

        val baseRag = RagChain(llm = claude, vectorStore = store, k = 8)
        // Apply reranking via MultiQueryVectorStore or directly in chain
        baseRag
    }

    suspend fun handleQuery(userMessage: String): String {
        return withKortexError {
            // Combine RAG + agent
            val contextDocs = ragWithReranking.invoke(userMessage)
            bot.run(\"$userMessage\n\nContext: $contextDocs\").output
        }.getOrDefault(\"Sorry, I couldn't process that.\") as String
    }
}
```

### Example 2: Document Q&A with Parent-Child Retrieval

```kotlin
suspend fun setupDocumentQA(context: Context, docsDir: File) {
    val embeddings = OpenAIEmbeddings(apiKey = \"...\")
    val childStore = RoomVectorStore(context, embeddings)
    val parentStore = ParentChildVectorStore(childStore)

    // Load and index documents
    val documents = DocumentLoader.fromDirectory(docsDir)
    parentStore.addParentDocuments(documents)

    val rag = RagChain(llm = claudeProvider, vectorStore = parentStore, k = 4)

    // Query
    println(rag.invoke(\"What was the total revenue in 2024?\"))
    // → Returns full parent document (not tiny chunks)
}
```

### Example 3: Multi-Step Workflow with Graph

```kotlin
val researchGraph = graph<String, String> {
    startAt(\"search\")

    node(\"search\") { state ->
        val query = state.getString(\"__input__\") ?: \"\"
        val results = webSearchTool.execute(query).output
        state.set(\"search_results\", results)
        state.set(\"__next__\", \"summarize\")
        state
    }

    node(\"summarize\") { state ->
        val results = state.getString(\"search_results\") ?: \"\"
        val summary = claude.chat(listOf(
            ChatMessage.User(\"Summarize these search results:\n$results\")
        )).text
        state.set(\"__output__\", summary)
        state.set(\"__next__\", END)
        state
    }
}

val result = researchGraph.run(\"Latest Android Compose features\")
```

---

## API Reference Summary

| Feature | File | Class / Function |
|---|---|---|
| Basic Chain | `kortex-core` | `kortex {}` builder, `Chain` interface |
| Typed Chain | `kortex-core` | `TypedChain<In, Out>`, `TypedChain.of()` |
| Retry | `kortex-core` | `.withRetry(maxRetries, baseDelayMs)` |
| Fallback | `kortex-core` | `.fallbackWith(chain)` |
| Memory | `kortex-core` / `kortex-rag` | `ConversationMemory`, `SummaryMemory`, `TokenWindowMemory`, `EntityMemory`, `io.kortex.rag.memory.VectorLookupMemory` |
| Agent | `kortex-agents` | `kortexAgent {}` builder, `AgentExecutor` |
| RAG | `kortex-rag` | `RagChain`, `VectorStore`, `ScoredDocument` |
| Advanced RAG | `kortex-rag` | `MultiQueryVectorStore`, `ParentChildVectorStore`, `MetadataFilter`, `Reranker` |
| Events | `kortex-core` | `EventListener`, `CompositeEventListener`, `ConsoleEventListener` |
| Errors | `kortex-core` | `KortexError` (sealed class), `withKortexError {}` |
| Templates | `kortex-core` | `TemplateEngine.fromString()`, `.fromFile()`, `.fromResource()` |
| Graph | `kortex-core` | `graph {}` builder, `GraphChain<In, Out>` |
| Compose UI | `kortex-compose` | `KortexChatScreen()`, `StreamingTextWithCursor()`, `AgentStatusView()` |

---

## Migration from v1.0 to v1.1

| v1.0 | v1.1 |
|---|---|
| `Chain.run(Map<String, Any>)` | `TypedChain<Input, Output>.run(Input)` |
| `chainA pipe chainB` | `chainA.pipe(chainB) // or .then()` |
| No retry/fallback | Built-in `.withRetry()`, `.fallbackWith()` |
| `ConversationMemory` only | 4 new memory types |
| Basic `RagChain` | `MultiQueryVectorStore`, `ParentChildVectorStore`, `Reranker` |
| No observability | `EventListener`, `CompositeEventListener` |
| No error types | Structured `KortexError` hierarchy |
| Simple prompt strings | `TemplateEngine` with hot-swapping |
| No graph support | `graph {}` builder for workflows |

---

## License

MIT © Kortex Contributors — see [LICENSE](LICENSE) for details.
