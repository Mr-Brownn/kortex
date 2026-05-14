package io.kortex.chain

/**
 * Selects a chain at runtime based on [router] logic.
 *
 * Usage:
 *   val router = RouterChain(
 *       router  = { if ("code" in it["input"].toString()) "code" else "general" },
 *       routes  = mapOf("code" to codeChain, "general" to generalChain),
 *       default = generalChain
 *   )
 */
class RouterChain(
    private val router: suspend (Map<String, Any>) -> String,
    private val routes: Map<String, Chain>,
    private val default: Chain? = null,
) : Chain {

    override val inputKeys  = listOf("input")
    override val outputKeys = listOf("output")

    override suspend fun run(inputs: Map<String, Any>): Map<String, Any> {
        val key = router(inputs)
        val chain = routes[key] ?: default
            ?: error("No route matched '$key' and no default chain set.")
        return chain.run(inputs)
    }
}
