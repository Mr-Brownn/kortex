package io.kortex.chain

/**
 * Runs a list of chains in order, passing each chain's outputs
 * as additional inputs to the next.
 */
class SequentialChain(
    private val chains: List<Chain>,
    override val inputKeys: List<String> = listOf("input"),
    override val outputKeys: List<String> = listOf("output"),
) : Chain {

    override suspend fun run(inputs: Map<String, Any>): Map<String, Any> {
        var context = inputs
        var lastOutput = emptyMap<String, Any>()

        for (chain in chains) {
            lastOutput = chain.run(context)
            context = context + lastOutput      // merge — later chains see earlier outputs
        }

        return lastOutput
    }
}
