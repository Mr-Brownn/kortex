package io.kortex.rag.splitter

import io.kortex.rag.document.Document

/**
 * Splits text into chunks of [chunkSize] characters with [chunkOverlap] overlap.
 */
class CharacterTextSplitter(
    private val chunkSize: Int = 1000,
    private val chunkOverlap: Int = 200,
    private val separator: String = "\n\n",
) : TextSplitter {

    override fun split(document: Document): List<Document> {
        val text = document.content
        val chunks = mutableListOf<String>()

        // Split by separator first
        val splits = text.split(separator).filter { it.isNotBlank() }
        val current = StringBuilder()

        for (split in splits) {
            if (current.length + split.length + separator.length > chunkSize && current.isNotEmpty()) {
                chunks.add(current.toString().trim())
                // Keep overlap
                val words = current.toString().split(" ")
                current.clear()
                val overlapWords = words.takeLast(chunkOverlap / 5)  // approx overlap
                current.append(overlapWords.joinToString(" "))
                if (current.isNotEmpty()) current.append(separator)
            }
            if (current.isNotEmpty()) current.append(separator)
            current.append(split)
        }
        if (current.isNotEmpty()) chunks.add(current.toString().trim())

        return chunks.mapIndexed { i, chunk ->
            Document(
                content  = chunk,
                metadata = document.metadata + mapOf("chunk" to i.toString(), "total_chunks" to chunks.size.toString()),
                id       = "${document.id}_chunk_$i"
            )
        }
    }
}
