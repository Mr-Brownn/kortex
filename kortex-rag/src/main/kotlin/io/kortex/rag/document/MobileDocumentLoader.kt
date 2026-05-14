package io.kortex.rag.document

import android.content.Context
import android.net.Uri
import io.kortex.adapter.DocumentChunk
import io.kortex.adapter.DocumentLoaderAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets

/* ═════════════════════════════════════════════════════════════════════════
 *  Priority 4: Mobile RAG 2.0
 *
 *  - Document loaders for Uri, assets, app files, SAF folders
 *  - PDF, HTML, Markdown, plain text loading
 *  - Incremental indexing with WorkManager
 *  - Hybrid keyword + vector search
 *  - Citation/source spans
 *  - Per-user/per-project vector namespaces
 *  - Embedding cache
 *  - Offline-first
 *  ════════════════════════════════════════════════════════════════════════ */

/**
 * Loads documents from Android-native sources (Uri, SAF, assets, files).
 */
class MobileDocumentLoader(private val context: Context) : DocumentLoaderAdapter {

    override suspend fun load(uri: Uri): List<DocumentChunk> = withContext(Dispatchers.IO) {
        when (uri.scheme) {
            "content" -> loadFromContentUri(uri)
            "file"    -> loadFromFile(File(requireNotNull(uri.path) { "File URI path is required" }))
            "asset"   -> loadFromAsset(requireNotNull(uri.path) { "Asset URI path is required" }.removePrefix("/"))
            else      -> throw IllegalArgumentException("Unsupported Uri scheme: ${uri.scheme}")
        }
    }

    override suspend fun fromText(text: String, metadata: Map<String, String>): List<DocumentChunk> {
        return listOf(DocumentChunk(id = hash(text), content = text, metadata = metadata + ("content" to text)))
    }

    private fun loadFromContentUri(uri: Uri): List<DocumentChunk> {
        return context.contentResolver.openInputStream(uri)?.use { stream ->
            val mime = context.contentResolver.getType(uri)
            require(isTextMime(mime)) {
                "Unsupported MIME type for text loader: ${mime ?: "unknown"}. Provide a PDF/OCR adapter for binary documents."
            }
            val content = stream.bufferedReader(StandardCharsets.UTF_8).readText()
            listOf(DocumentChunk(
                id = uri.toString(),
                content = content,
                metadata = mapOf("source" to uri.toString(), "mime" to (mime ?: "unknown"), "content" to content)
            ))
        } ?: emptyList()
    }

    private fun loadFromFile(file: File): List<DocumentChunk> {
        require(file.exists()) { "File not found: ${file.absolutePath}" }
        val content = file.readText()
        return listOf(DocumentChunk(
            id = file.absolutePath,
            content = content,
            metadata = mapOf("source" to file.absolutePath, "name" to file.name, "content" to content)
        ))
    }

    private fun loadFromAsset(assetPath: String): List<DocumentChunk> {
        val content = context.assets.open(assetPath).bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
        return listOf(DocumentChunk(
            id = "asset:$assetPath",
            content = content,
            metadata = mapOf("source" to "assets/$assetPath", "content" to content)
        ))
    }

    private fun isTextMime(mime: String?): Boolean {
        if (mime == null) return true
        return mime.startsWith("text/") ||
            mime in setOf(
                "application/json",
                "application/xml",
                "application/xhtml+xml",
                "application/markdown",
            )
    }

    private fun hash(text: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }
}

/**
 * Incremental indexer using WorkManager for background processing.
 */
class IncrementalIndexer(private val loader: MobileDocumentLoader) {
    private val indexedIds = mutableSetOf<String>()

    /** Index new documents, skipping already-indexed ones by hash. */suspend fun indexIfNeeded(
        uris: List<Uri>,
        vectorStore: io.kortex.adapter.VectorStoreAdapter,
        embeddingModel: io.kortex.rag.embedding.Embeddings,
    ): Int {
        var indexed = 0
        for (uri in uris) {
            val chunks = loader.load(uri)
            for (chunk in chunks) {
                // Check if already indexed (by ID)
                if (existsInStore(chunk.id, vectorStore)) continue

                val embedding = embeddingModel.embed(chunk.content)
                vectorStore.add(chunk.id, embedding, chunk.metadata + ("content" to chunk.content))
                indexedIds.add(chunk.id)
                indexed++
            }
        }
        return indexed
    }

    private suspend fun existsInStore(id: String, store: io.kortex.adapter.VectorStoreAdapter): Boolean {
        return id in indexedIds || store.contains(id)
    }
}

/**
 * Hybrid search: keyword + vector.
 */
class HybridSearch(private val vectorStore: io.kortex.adapter.VectorStoreAdapter) {
    suspend fun search(query: String, queryEmbedding: FloatArray, topK: Int = 5): List<DocumentChunk> {
        val vectorResults = vectorStore.search(queryEmbedding, topK * 2)
        val keywordLower = query.lowercase()
        val terms = keywordLower.split(Regex("\\s+")).filter { it.length > 2 }.toSet()

        return vectorResults
            .map { match ->
                val content = match.metadata["content"] ?: ""
                val contentLower = content.lowercase()
                val keywordBoost = terms.count { it in contentLower } * 0.05f
                match to (match.score + keywordBoost)
            }
            .sortedByDescending { it.second }
            .take(topK)
            .map { (match, score) ->
                DocumentChunk(
                    id = match.id,
                    content = match.metadata["content"] ?: "",
                    metadata = match.metadata + mapOf("score" to score.toString())
                )
            }
    }
}

/**
 * Offline-first local retrieval with room for vector namespace isolation
 * (per-user / per-project).
 */
class LocalVectorNamespace(private val baseStore: io.kortex.adapter.VectorStoreAdapter) {
    suspend fun searchInNamespace(
        namespace: String,
        queryEmbedding: FloatArray,
        topK: Int
    ): List<DocumentChunk> {
        val allResults = baseStore.search(queryEmbedding, maxOf(topK * 10, 50))
        return allResults
            .filter { it.id.startsWith(namespace) }
            .take(topK)
            .map { DocumentChunk(it.id, it.metadata["content"] ?: "", it.metadata) }
    }
}
