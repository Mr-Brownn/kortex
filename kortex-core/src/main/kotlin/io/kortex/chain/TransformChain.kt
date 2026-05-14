package io.kortex.chain

/**
 * A chain that applies a pure transformation — no LLM required.
 * Useful as pre/post-processing steps in a SequentialChain.
 */
class TransformChain(
    override val inputKeys: List<String>,
    override val outputKeys: List<String>,
    private val transform: suspend (Map<String, Any>) -> Map<String, Any>,
) : Chain {
    override suspend fun run(inputs: Map<String, Any>): Map<String, Any> = transform(inputs)
}
