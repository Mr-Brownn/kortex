package io.kortex.chain

import io.kortex.core.Kortex
import io.kortex.error.KortexError

/**
 * Runs [primary]; if it throws a [KortexError], falls back to [backup].
 *
 * ```kotlin
 * val robust = FallbackChain(primary = expensiveChain, backup = cheapChain)
 * ```
 */
class FallbackChain<Input, Output>(
    private val primary: TypedChain<Input, Output>,
    private val backup: TypedChain<Input, Output>,
) : TypedChain<Input, Output> {

    override suspend fun run(input: Input): Output {
        return try {
            primary.run(input)
        } catch (e: KortexError) {
            Kortex.log("FallbackChain", "Primary failed (${e.message}), falling back to backup.")
            backup.run(input)
        }
    }
}
