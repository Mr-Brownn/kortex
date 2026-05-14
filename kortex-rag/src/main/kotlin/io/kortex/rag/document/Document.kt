package io.kortex.rag.document

/**
 * A piece of text with associated metadata.
 */
data class Document(
    val content: String,
    val metadata: Map<String, String> = emptyMap(),
    val id: String = java.util.UUID.randomUUID().toString(),
)
