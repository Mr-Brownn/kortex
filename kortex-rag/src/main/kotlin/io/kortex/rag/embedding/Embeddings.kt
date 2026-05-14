package io.kortex.rag.embedding

interface Embeddings {
    /** Embed a single text. Returns a float vector. */
    suspend fun embed(text: String): FloatArray

    /** Embed multiple texts (batched for efficiency). */
    suspend fun embedBatch(texts: List<String>): List<FloatArray> =
        texts.map { embed(it) }
}

/** Cosine similarity between two vectors. */
fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
    require(a.size == b.size) { "Vector dimension mismatch: ${a.size} vs ${b.size}" }
    var dot = 0f; var normA = 0f; var normB = 0f
    for (i in a.indices) { dot += a[i] * b[i]; normA += a[i] * a[i]; normB += b[i] * b[i] }
    return if (normA == 0f || normB == 0f) 0f else dot / (Math.sqrt(normA.toDouble()) * Math.sqrt(normB.toDouble())).toFloat()
}
