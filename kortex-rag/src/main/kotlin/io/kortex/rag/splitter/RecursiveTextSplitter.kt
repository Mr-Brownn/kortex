package io.kortex.rag.splitter

import io.kortex.rag.document.Document

/**
 * Tries to split on semantically meaningful boundaries first
 * (paragraphs → sentences → words → characters).
 */
class RecursiveTextSplitter(
    private val chunkSize: Int = 1000,
    private val chunkOverlap: Int = 200,
    private val separators: List<String> = listOf("\n\n", "\n", ". ", " ", ""),
) : TextSplitter {

    override fun split(document: Document): List<Document> {
        val chunks = splitText(document.content, separators)
        return chunks.mapIndexed { i, chunk ->
            Document(
                content  = chunk,
                metadata = document.metadata + mapOf("chunk" to i.toString()),
                id       = "${document.id}_chunk_$i"
            )
        }
    }

    private fun splitText(text: String, seps: List<String>): List<String> {
        if (text.length <= chunkSize) return listOf(text)

        val sep = seps.firstOrNull { it in text } ?: seps.last()
        val parts = if (sep.isEmpty()) text.chunked(chunkSize) else text.split(sep)

        val chunks = mutableListOf<String>()
        val current = StringBuilder()

        for (part in parts) {
            val candidate = if (current.isEmpty()) part else "$current$sep$part"
            if (candidate.length <= chunkSize) {
                current.clear(); current.append(candidate)
            } else {
                if (current.isNotEmpty()) chunks.add(current.toString())
                // Part itself is too large — recurse
                if (part.length > chunkSize) {
                    chunks.addAll(splitText(part, seps.drop(1).ifEmpty { listOf("") }))
                    current.clear()
                } else {
                    current.clear(); current.append(part)
                }
            }
        }
        if (current.isNotEmpty()) chunks.add(current.toString())
        return chunks
    }
}
