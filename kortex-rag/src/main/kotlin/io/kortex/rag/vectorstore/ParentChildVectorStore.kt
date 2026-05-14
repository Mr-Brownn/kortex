package io.kortex.rag.vectorstore

import io.kortex.rag.document.Document

/**
 * Parent-child vector store (Recommendation #2: Better RAG).
 *
 * Stores small child chunks for embedding (better semantic matching),
 * but returns the **parent document** for context (better quality).
 *
 * ```kotlin
 * val pcStore = ParentChildVectorStore(childStore)
 * pcStore.addParentDocuments(parents)   // auto-split into children internally
 * val results = pcStore.similaritySearch("refund policy", k = 4)
 * // results contain full parent docs, not tiny chunks
 * ```
 */
class ParentChildVectorStore(
    private val delegate: VectorStore,
) : VectorStore {

    /** Maps each child ID to its parent document. */
    private val childToParent = mutableMapOf<String, String>()
    private val parentsDocs = mutableMapOf<String, Document>()

    override suspend fun addDocuments(documents: List<Document>) {
        // Treat input as parent docs — auto-split and store children
        val childDocs = documents.flatMap { parent ->
            val children = splitIntoChildren(parent)
            parentDocs[parent.id] = parent
            children.forEach { child ->
                childToParent[child.id] = parent.id
            }
            children
        }
        delegate.addDocuments(childDocs)
    }

    override suspend fun similaritySearch(query: String, k: Int): List<ScoredDocument> {
        val children = delegate.similaritySearch(query, k = k * 3) // retrieve top 3*k children
        return children
            .groupBy { child ->
                val parentId = childToParent[child.document.id]
                parentId ?: child.document.id
            }
            .flatMap { (parentId, childMatches) ->
                val bestScore = childMatches.maxOfOrNull { it.score } ?: 0f
                parentDocs[parentId]?.let { parentDoc ->
                    listOf(ScoredDocument(parentDoc, bestScore))
                } ?: emptyList()
            }
            .distinctBy { it.document.id }
            .sortedByDescending { it.score }
            .take(k)
    }

    override suspend fun clear() {
        childToParent.clear()
        parentDocs.clear()
        delegate.clear()
    }

    // ── internal ──────────────────────────────────────────────────────────
    private val parentDocs = mutableMapOf<String, Document>()

    private fun splitIntoChildren(parent: Document, chunkSize: Int = 500): List<Document> {
        return parent.content
            .chunked(chunkSize)
            .mapIndexed { i, chunk ->
                Document(
                    content = chunk,
                    metadata = parent.metadata + mapOf("parent_id" to parent.id, "chunk" to i.toString()),
                    id = "${parent.id}_chunk_$i"
                )
            }
    }
}
