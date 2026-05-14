package io.kortex.rag.vectorstore

import io.kortex.rag.document.Document

/**
 * Vector store interface — store embeddings, retrieve by similarity.
 *
 * Supports advanced queries with [MetadataFilter] and [Reranker]
 * (Recommendation #2: Better RAG).
 */
interface VectorStore {
    /** Add documents (embeds them internally). */
    suspend fun addDocuments(documents: List<Document>)

    /** Add a single document. */
    suspend fun addDocument(document: Document) = addDocuments(listOf(document))

    /** Find the [k] most similar documents to [query]. */
    suspend fun similaritySearch(query: String, k: Int = 4): List<ScoredDocument>

    /** Find the [k] most similar documents with optional filters. */
    suspend fun similaritySearch(
        query: String,
        k: Int = 4,
        filter: MetadataFilter?,    // nullable for backwards compat
    ): List<ScoredDocument> = similaritySearch(query, k)

    /** Delete all stored documents. */
    suspend fun clear()
}

data class ScoredDocument(
    val document: Document,
    val score: Float,
)
