package io.kortex.local

import ai.onnxruntime.*
import android.content.Context
import io.kortex.rag.embedding.Embeddings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * On-device embeddings via ONNX Runtime.
 *
 * ⚠️ **EXPERIMENTAL** — the built-in [tokenize] is a naive whitespace/hash tokenizer
 * that does NOT match the WordPiece / SentencePiece vocabularies these models were
 * trained with. Results will be semantically meaningless until you supply a real
 * tokenizer via [LocalEmbeddingsConfig.tokenizer].
 *
 * Recommended models (small & fast on mobile):
 *   - all-MiniLM-L6-v2  (384 dims, ~23MB)
 *   - all-MiniLM-L12-v2 (384 dims, ~33MB)
 *   - BGE-small-en-v1.5 (384 dims, ~24MB)
 *
 * Export to ONNX:
 *   optimum-cli export onnx --model sentence-transformers/all-MiniLM-L6-v2 ./minilm
 *
 * Then place model.onnx in assets/embeddings/model.onnx
 */
@ExperimentalLocalLLM
class LocalEmbeddings(
    private val context: Context,
    private val config: LocalEmbeddingsConfig = LocalEmbeddingsConfig(),
) : Embeddings {

    private val env = OrtEnvironment.getEnvironment()
    private var session: OrtSession? = null

    suspend fun load() = withContext(Dispatchers.IO) {
        val bytes = File(config.modelPath).takeIf { it.exists() }?.readBytes()
            ?: context.assets.open(config.modelPath).readBytes()
        session = env.createSession(bytes, OrtSession.SessionOptions().apply {
            addNnapi()
        })
    }

    fun release() { session?.close(); session = null }

    override suspend fun embed(text: String): FloatArray =
        embedBatch(listOf(text)).first()

    override suspend fun embedBatch(texts: List<String>): List<FloatArray> =
        withContext(Dispatchers.IO) {
            val sess = session ?: error("LocalEmbeddings: call load() before use.")
            texts.map { text ->
                val inputIds = tokenize(text)
                val attentionMask = LongArray(inputIds.size) { 1L }

                val inputs = mapOf(
                    "input_ids"      to OnnxTensor.createTensor(env, arrayOf(inputIds)),
                    "attention_mask" to OnnxTensor.createTensor(env, arrayOf(attentionMask)),
                )

                sess.run(inputs).use { outputs ->
                    @Suppress("UNCHECKED_CAST")
                    val pooled = outputs.get("sentence_embedding").orElse(null)?.value as? Array<FloatArray>
                        ?: meanPool(
                            outputs.get("last_hidden_state").orElseThrow {
                                IllegalStateException("LocalEmbeddings: model output must include sentence_embedding or last_hidden_state.")
                            }.value as Array<Array<FloatArray>>,
                            attentionMask,
                        )
                    normalize(pooled[0])
                }
            }
        }

    /**
     * Tokenize input. Uses [LocalEmbeddingsConfig.tokenizer] if supplied;
     * otherwise falls back to a naive hash tokenizer (semantically meaningless —
     * for smoke-testing wiring only).
     */
    private fun tokenize(text: String): LongArray {
        config.tokenizer?.let { return it.encode(text) }
        return text.split(" ").take(config.maxSeqLength - 2)
            .map { it.hashCode().toLong().and(0xFFFFF) + 1 }
            .let { longArrayOf(101L) + it.toLongArray() + longArrayOf(102L) }
    }

    private fun meanPool(hidden: Array<Array<FloatArray>>, mask: LongArray): Array<FloatArray> {
        val dims = hidden[0][0].size
        val result = FloatArray(dims)
        var count = 0
        hidden[0].forEachIndexed { i, vec ->
            if (i < mask.size && mask[i] == 1L) { vec.forEachIndexed { j, v -> result[j] += v }; count++ }
        }
        if (count > 0) result.forEachIndexed { i, v -> result[i] = v / count }
        return arrayOf(result)
    }

    private fun normalize(vec: FloatArray): FloatArray {
        val norm = Math.sqrt(vec.sumOf { (it * it).toDouble() }).toFloat()
        return if (norm == 0f) vec else FloatArray(vec.size) { vec[it] / norm }
    }
}

@ExperimentalLocalLLM
class LocalEmbeddingsConfig {
    var modelPath: String = "embeddings/model.onnx"
    var maxSeqLength: Int = 128
    var embeddingDim: Int = 384

    /**
     * Real WordPiece/SentencePiece tokenizer. If null, a (meaningless) hash tokenizer
     * is used and you will only be exercising wiring, not semantic embedding.
     */
    var tokenizer: Tokenizer? = null
}
