package io.kortex.rag.vectorstore

import io.kortex.llm.LLM
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Multi-query vector store wrapper (Recommendation #2: Better RAG).
 *
 * Instead of embedding the user query once, this class generates
 * [N] rephrased variants and concatenates the top results from each
 * query, improving recall on underspecified or ambiguous queries.
 *
 * Usage:
 * ```kotlin
 * val multi = MultiQueryVectorStore(store, llm)
 * val docs = multi.similaritySearch("refund policy", k = 4)
 * ```
 */
class MultiQueryVectorStore(
    private val delegate: VectorStore,
    private val llm: LLM,
    private val numQueries: Int = 3,
) : VectorStore by delegate {

    override suspend fun similaritySearch(query: String, k: Int): List<ScoredDocument> {
        // 1. Generate rephrased queries
        val variants = buildList {
            add(query) // original
            repeat(numQueries - 1) { idx ->
                val prompt = buildString {
                    appendLine("Rephrase the following query in a different way. " +
                            "Respond ONLY with the rephrased query, nothing else.")
                    appendLine("Query: $query")
                }
                val variant = runCatching { llm.generate(prompt).text.trim() }.getOrNull()
                if (!variant.isNullOrBlank() && variant != query) add(variant)
            }
        }

        // 2. Retrieve from all variants in parallel
        val all = coroutineScope {
            variants
                .map { variant -> async { delegate.similaritySearch(variant, k = k) } }
                .awaitAll()
                .flatten()
        }

        // 3. Deduplicate and re-score
        return all
            .groupBy { it.document.id }
            .map { (_, matches) ->
                val best = matches.maxByOrNull { it.score }
                best ?: ScoredDocument(matches.first().document, 0f)
            }
            .sortedByDescending { it.score }
            .take(k)
    }

    override suspend fun addDocuments(documents: List<io.kortex.rag.document.Document>) {
        delegate.addDocuments(documents)
    }

    override suspend fun similaritySearch(query: String, k: Int, filter: MetadataFilter?): List<ScoredDocument> {
        return similaritySearch(query, k)
    }
    override suspend fun clear() = delegate.clear()
}
