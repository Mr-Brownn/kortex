package io.kortex.rag.vectorstore

import io.kortex.chain.TypedChain
import io.kortex.llm.ChatMessage
import io.kortex.llm.LLM

/**
 * Interface for reranking retrieved documents (Recommendation #2).
 *
 * After initial vector search returns a list of candidates,
 * a reranker re-scores them using a finer-grained model or
 * an LLM-based cross-encoder, boosting precision.
 */
interface Reranker {
    /**
     * Re-score the given [candidates] against the [query].
     *
     * @return A new list of [ScoredDocument] sorted by the reranked score.
     */
    suspend fun rerank(query: String, candidates: List<ScoredDocument>): List<ScoredDocument>
}

/**
 * Simple in-place reranker based on keyword overlap (lightweight, no LLM call).
 */
class KeywordReranker : Reranker {
    override suspend fun rerank(query: String, candidates: List<ScoredDocument>): List<ScoredDocument> {
        val terms = query.lowercase().split("\\s+".toRegex()).toSet()
        return candidates.map { (doc, score) ->
            val overlap = terms.count { it in doc.content.lowercase() }
            doc to (score + overlap * 0.001f) // tiny bump + original score
        }
            .sortedByDescending { it.second }
            .map { ScoredDocument(it.first, it.second) }
    }
}

/**
 * LLM-based reranker: asks the model to score each document 0-100.
 *
 * **Costly** — use only when high precision is worth the latency.
 */
class LLMReranker(private val llm: LLM) : Reranker {
    override suspend fun rerank(query: String, candidates: List<ScoredDocument>): List<ScoredDocument> {
        val scored = candidates.map { (doc, _) ->
            val prompt = "Score 0-100 how relevant the following document is to the query. " +
                    "Respond ONLY with an integer.\n\n" +
                    "Query: $query\n" +
                    "Document: ${doc.content.take(500)}"

            val score = runCatching {
                llm.generate(prompt).text.trim().takeWhile { it.isDigit() }.toFloatOrNull() ?: 0f
            }.getOrDefault(0f)

            ScoredDocument(doc, score)
        }
        return scored.sortedByDescending { it.score }
    }
}
