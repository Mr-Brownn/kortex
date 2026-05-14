package io.kortex.adapter

import io.kortex.tool.v2.ToolResult
import kotlinx.coroutines.flow.Flow

/* ═════════════════════════════════════════════════════════════════════════
 *  Priority 3: Adapter Interfaces — plug-in system for clean architecture
 * ═════════════════════════════════════════════════════════════════════════

These are **abstraction contracts**. Users can plug their own:
- OkHttp → HTTP adapter
- Room      → Vector store adapter
- DataStore → Secrets adapter
- WorkManager → Background execution adapter
- ML Kit    → OCR / image understanding adapter

*/

/** Search over documents, the web, or a knowledge base */interface SearchAdapter {
    suspend fun search(query: String, topK: Int = 5): List<SearchDocument>
}

data class SearchDocument(
    val title: String,
    val content: String,
    val sourceUrl: String? = null,
    val score: Float = 0f,
)

/** Vector store — can be Room, Chroma, Redis, Pinecone, etc. */interface VectorStoreAdapter {
    suspend fun add(id: String, vector: FloatArray, metadata: Map<String, String>)
    suspend fun search(queryVector: FloatArray, topK: Int): List<VectorMatch>
    suspend fun contains(id: String): Boolean = false
    suspend fun remove(id: String)
    suspend fun clear()
}

data class VectorMatch(val id: String, val score: Float, val metadata: Map<String, String>)

/** Document loaders — SAF, assets, files, PDF, HTML */interface DocumentLoaderAdapter {
    suspend fun load(uri: android.net.Uri): List<DocumentChunk>
    suspend fun fromText(text: String, metadata: Map<String, String> = emptyMap()): List<DocumentChunk>
}

data class DocumentChunk(
    val id: String,
    val content: String,
    val metadata: Map<String, String> = emptyMap(),
    val embedding: FloatArray? = null,
)

/** Speech: STT, TTS, or voice assistant */interface SpeechAdapter {
    suspend fun transcribe(audio: ByteArray, language: String = "en-US"): ToolResult<String>
    suspend fun synthesize(text: String, language: String = "en-US"): ToolResult<ByteArray>
}

/** Image understanding — multimodal input */interface ImageModelAdapter {
    suspend fun describe(image: ByteArray, prompt: String? = null): ToolResult<String>
    suspend fun caption(image: ByteArray): ToolResult<String>
}

/** Analytics / observability — send to your backend */interface AnalyticsAdapter {
    suspend fun track(event: String, properties: Map<String, Any>)
    suspend fun log(span: TraceSpan)
}

data class TraceSpan(
    val name: String,
    val startMs: Long,
    val endMs: Long? = null,
    val attributes: Map<String, String> = emptyMap(),
)

/** Secrets & settings — encrypted prefs, DataStore, etc. */interface SecretsAdapter {
    suspend fun get(key: String): String?
    suspend fun set(key: String, value: String)
    suspend fun remove(key: String)
}

/** Network — HTTP client abstraction */interface NetworkAdapter {
    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): ToolResult<String>
    suspend fun post(url: String, body: String, headers: Map<String, String> = emptyMap()): ToolResult<String>
    suspend fun stream(url: String, body: String, headers: Map<String, String> = emptyMap()): Flow<String>
}

/** Background execution — coroutine, WorkManager, etc. */interface BackgroundExecutionAdapter {
    suspend fun <T> runInBackground(name: String, block: suspend () -> T): T
    fun cancel(name: String)
    fun isRunning(name: String): Boolean
}
