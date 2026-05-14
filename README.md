# Kortex

> **LLM orchestration for Android, natively.**

Kortex is a Kotlin-first SDK for building LLM-powered Android apps — chains, agents, RAG, streaming, and Compose UI bindings, all with proper lifecycle awareness.

---

## Installation

### JitPack Alpha

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}

// build.gradle.kts (app)
implementation("com.github.Mr-Brownn.kortex:kortex-core:v0.1.0-alpha01")
implementation("com.github.Mr-Brownn.kortex:kortex-providers:v0.1.0-alpha01")
implementation("com.github.Mr-Brownn.kortex:kortex-agents:v0.1.0-alpha01")   // optional
implementation("com.github.Mr-Brownn.kortex:kortex-rag:v0.1.0-alpha01")      // optional
implementation("com.github.Mr-Brownn.kortex:kortex-compose:v0.1.0-alpha01")  // optional
implementation("com.github.Mr-Brownn.kortex:kortex-local:v0.1.0-alpha01")    // optional, ONNX local models
```

---

## Quick Start

```kotlin
// 1. Create a provider
val claude = AnthropicProvider {
    apiKey = "sk-ant-..."
    model  = AnthropicModels.CLAUDE_SONNET
}

// 2. Build a chain
val chain = kortex {
    llm(claude)
    system("You are a concise assistant.")
    memory { conversation(maxMessages = 20) }
}

// 3. Invoke
val answer = chain.invoke("What is XAUUSD?")

// 4. Stream
chain.stream("Tell me about gold trading").collect { chunk ->
    print(chunk)
}
```

---

## Providers

```kotlin
// Claude (Anthropic)
AnthropicProvider { apiKey = "..."; model = AnthropicModels.CLAUDE_SONNET }

// OpenAI
OpenAIProvider { apiKey = "..."; model = OpenAIModels.GPT_5_5 }

// Gemini
GeminiProvider { apiKey = "..."; model = GeminiModels.GEMINI_2_5_FLASH }

// OpenRouter (300+ models via one key)
OpenRouterProvider { apiKey = "..."; model = "deepseek/deepseek-v4" }

// NVIDIA NIM (GPU-accelerated cloud inference)
NvidiaProvider { apiKey = "nvapi-..."; model = NvidiaModels.KIMI_K2_6 }

// Local (ONNX on-device)
OnnxProvider(context) { modelPath = "phi3-mini.onnx" }.also { it.load() }
```

---

## Chains

```kotlin
// Simple
val chain = kortex { llm(provider); system("...") }

// Sequential — chain A output feeds chain B
val pipeline = chainA pipe chainB pipe chainC

// Router — pick a chain based on input
val router = RouterChain(
    router = { if ("code" in it["input"].toString()) "code" else "general" },
    routes = mapOf("code" to codeChain, "general" to generalChain)
)
```

---

## Agents (ReAct)

```kotlin
val agent = kortexAgent {
    llm(claudeProvider)
    tools(
        CalculatorTool(),
        DateTimeTool(),
        WebSearchTool(),
        ClipboardTool(context),
        BatteryTool(context),
    )
    maxIterations = 8
}

val result = agent.run("What is 15% of 3200 and what is today's date?")
println(result.output)
result.steps.forEach { println("${it.action} → ${it.observation}") }
```

---

## RAG (Retrieval-Augmented Generation)

```kotlin
// Set up embeddings + vector store
val embeddings = OpenAIEmbeddings(apiKey = "sk-...")
val store = RoomVectorStore(context, embeddings)

// Index documents
val docs = DocumentLoader.fromDirectory(File(filesDir, "docs"))
val chunks = RecursiveTextSplitter(chunkSize = 800).splitAll(docs)
store.addDocuments(chunks)

// Query
val rag = RagChain(llm = claudeProvider, vectorStore = store, k = 4)
val answer = rag.invoke("What is the refund policy?")
```

---

## Compose UI

```kotlin
// Drop-in chat screen
val chain = kortex { llm(provider); memory { conversation() } }
val vm = ChatViewModel(chain)

KortexChatScreen(viewModel = vm, title = "My AI App")

// Streaming text composable
StreamingTextWithCursor(flow = chain.stream("Tell me a story"))

// Agent status UI
AgentStatusView(state = agentUiState)
```

---

## Memory

```kotlin
// In-memory (default)
memory { conversation(maxMessages = 50) }

// Summarising (compresses old messages with LLM)
val mem = SummaryMemory(llm = provider, recentCount = 10)
// Call mem.compress() after each turn to keep token usage low
```

---

## Module Overview

| Module | What it does |
|---|---|
| `kortex-core` | Interfaces, chains, memory, prompts, DSL |
| `kortex-providers` | Claude, OpenAI, Gemini, OpenRouter, NVIDIA NIM |
| `kortex-agents` | ReAct agents, tool runner, built-in tools |
| `kortex-rag` | Document loaders, splitters, embeddings, Room vector store |
| `kortex-compose` | StreamingText, ChatScreen, AgentStatusView composables |
| `kortex-local` | On-device ONNX inference and embeddings |

---

## License

MIT © Kortex Contributors
