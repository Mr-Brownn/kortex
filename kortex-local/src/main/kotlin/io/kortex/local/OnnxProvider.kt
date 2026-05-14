package io.kortex.local

import ai.onnxruntime.*
import android.content.Context
import io.kortex.llm.ChatMessage
import io.kortex.llm.LLM
import io.kortex.llm.LLMResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Marks APIs that are **not yet production-ready**.
 *
 * Using these APIs requires opt-in:
 * ```kotlin
 * @OptIn(ExperimentalLocalLLM::class)
 * val llm = OnnxProvider(context) { modelPath = "phi3.onnx" }
 * ```
 */
@RequiresOptIn(
    message = "Local ONNX LLM support is experimental. The shipped tokenizer / decoder are placeholders; " +
        "real inference requires plugging in a SentencePiece/HF tokenizer. Do not ship to production.",
    level = RequiresOptIn.Level.ERROR,
)
@Retention(AnnotationRetention.BINARY)
annotation class ExperimentalLocalLLM

/**
 * Local LLM provider via ONNX Runtime.
 *
 * ⚠️ **EXPERIMENTAL** — the bundled [Tokenizer] and [Decoder] are no-ops.
 * A production caller MUST supply real implementations (e.g. SentencePiece,
 * HuggingFace tokenizers-android, or a Kotlin port). Without them this
 * provider throws [NotImplementedError] on [chat]/[streamChat].
 *
 * Prerequisites:
 *   1. Add to build.gradle:
 *      implementation("com.microsoft.onnxruntime:onnxruntime-android:1.18.0")
 *   2. Export your model to ONNX format (e.g. via Hugging Face Optimum).
 *   3. Place the .onnx file in assets or files dir.
 *   4. Supply a [Tokenizer] and [Decoder] implementation.
 *
 * Supported model families (when exported to ONNX + correct tokenizer):
 *   - Phi-3-mini, Phi-3.5-mini
 *   - Gemma-2B, Gemma-2-2B
 *   - LLaMA-3.2-1B, LLaMA-3.2-3B
 *   - TinyLlama-1.1B
 */
@ExperimentalLocalLLM
class OnnxProvider(
    private val context: Context,
    private val config: OnnxConfig,
) : LLM {

    constructor(context: Context, block: OnnxConfig.() -> Unit) : this(context, OnnxConfig().apply(block))

    override val modelId: String get() = config.modelPath

    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private var session: OrtSession? = null

    /** Load the ONNX model. Call this before using the provider. */
    suspend fun load() = withContext(Dispatchers.IO) {
        val modelBytes = loadModelBytes()
        val options = OrtSession.SessionOptions().apply {
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            addNnapi()   // Use Android NNAPI for acceleration
        }
        session = env.createSession(modelBytes, options)
    }

    /** Release model from memory. */
    fun release() {
        session?.close()
        session = null
    }

    override suspend fun generate(prompt: String): LLMResult =
        chat(listOf(ChatMessage.User(prompt)))

    override suspend fun chat(messages: List<ChatMessage>): LLMResult {
        val sess = session ?: error("OnnxProvider: call load() before using the provider.")
        val tok = config.tokenizer ?: throw tokenizerMissing()
        val dec = config.decoder ?: throw decoderMissing()
        val prompt = formatMessages(messages)

        return withContext(Dispatchers.IO) {
            val ids = tok.encode(prompt)
            val inputs = mapOf("input_ids" to OnnxTensor.createTensor(env, arrayOf(ids)))
            sess.run(inputs).use { outputs ->
                val generatedText = dec.decodeFull(outputs, tok)
                LLMResult(text = generatedText, model = config.modelPath)
            }
        }
    }

    override fun streamChat(messages: List<ChatMessage>): Flow<String> = flow {
        val sess = session ?: error("OnnxProvider: call load() before using the provider.")
        val tok = config.tokenizer ?: throw tokenizerMissing()
        val dec = config.decoder ?: throw decoderMissing()
        val prompt = formatMessages(messages)
        var ids = tok.encode(prompt)

        withContext(Dispatchers.IO) {
            repeat(config.maxNewTokens) {
                val inputs = mapOf("input_ids" to OnnxTensor.createTensor(env, arrayOf(ids)))
                sess.run(inputs).use { outputs ->
                    val nextToken = dec.nextToken(outputs, config)
                    if (nextToken == config.eosTokenId || nextToken < 0) return@withContext
                    val piece = tok.decode(nextToken)
                    if (piece.isNotEmpty()) emit(piece)
                    ids = ids + nextToken.toLong()
                }
            }
        }
    }

    // ── Private helpers ──────────────────────────────────────────

    private fun loadModelBytes(): ByteArray {
        val file = File(config.modelPath)
        return if (file.exists()) file.readBytes()
        else context.assets.open(config.modelPath).readBytes()
    }

    /**
     * Format chat messages into a single prompt string.
     * Uses ChatML format — override [OnnxConfig.promptFormatter] for model-specific templates.
     */
    private fun formatMessages(messages: List<ChatMessage>): String =
        config.promptFormatter?.invoke(messages) ?: defaultChatMl(messages)

    private fun defaultChatMl(messages: List<ChatMessage>): String = buildString {
        messages.forEach { msg ->
            when (msg) {
                is ChatMessage.System    -> append("<|system|>\n${msg.content}<|end|>\n")
                is ChatMessage.User      -> append("<|user|>\n${msg.content}<|end|>\n")
                is ChatMessage.Assistant -> append("<|assistant|>\n${msg.content}<|end|>\n")
                is ChatMessage.Tool      -> append("<|tool|>\n${msg.name}: ${msg.content}<|end|>\n")
            }
        }
        append("<|assistant|>\n")
    }

    private fun tokenizerMissing() = NotImplementedError(
        "OnnxProvider: no Tokenizer configured. Set config.tokenizer to a real implementation " +
            "(e.g. SentencePiece / HF tokenizers-android). The placeholder shipped with Kortex " +
            "is intentionally non-functional."
    )

    private fun decoderMissing() = NotImplementedError(
        "OnnxProvider: no Decoder configured. Set config.decoder to a real implementation " +
            "capable of reading your model's logits tensor (shape and dtype vary per model)."
    )
}

/**
 * Abstraction over the model tokenizer. Must be supplied by callers.
 */
@ExperimentalLocalLLM
interface Tokenizer {
    fun encode(text: String): LongArray
    fun decode(tokenId: Int): String
    fun decodeAll(tokenIds: IntArray): String =
        tokenIds.joinToString("") { decode(it) }
}

/**
 * Abstraction over the logits decoder. Implementations pick the next token (greedy,
 * top-k, top-p, temperature, etc.) given the model's output tensor.
 */
@ExperimentalLocalLLM
interface Decoder {
    /** Return the next token id to emit, or the [OnnxConfig.eosTokenId] to stop. */
    fun nextToken(outputs: OrtSession.Result, config: OnnxConfig): Int

    /** Decode a complete non-streaming call to a single string. */
    fun decodeFull(outputs: OrtSession.Result, tokenizer: Tokenizer): String
}

@ExperimentalLocalLLM
class OnnxConfig {
    /** Path to .onnx file — either absolute path or assets filename. */
    var modelPath: String = "model.onnx"
    var maxNewTokens: Int = 512
    var temperature: Float = 0.7f
    var topP: Float = 0.9f
    var eosTokenId: Int = 2  // model-specific

    /** Tokenizer implementation. **Must be supplied** — there is no default. */
    var tokenizer: Tokenizer? = null

    /** Decoder implementation. **Must be supplied** — there is no default. */
    var decoder: Decoder? = null

    /** Optional override for chat templating (defaults to ChatML). */
    var promptFormatter: ((List<ChatMessage>) -> String)? = null
}
