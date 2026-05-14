package io.kortex.chain

import io.kortex.error.KortexError
import io.kortex.core.Kortex
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

/**
 * Internal: wraps a [TypedChain] with exponential-backoff retry.
 */
class RetryDecorator<Input, Output>(
    private val inner: TypedChain<Input, Output>,
    private val maxRetries: Int,
    private val baseDelayMs: Long,
) : TypedChain<Input, Output> {

    override suspend fun run(input: Input): Output {
        var lastError: Throwable? = null
        repeat(maxRetries + 1) { attempt ->
            try {
                return@run inner.run(input)
            } catch (e: KortexError) {
                lastError = e
                if (attempt < maxRetries) {
                    val delayMs = baseDelayMs * (1L shl attempt) // exponential
                    Kortex.log("RetryDecorator", "attempt=${attempt + 1} failed, retrying in ${delayMs}ms")
                    delay(delayMs)
                }
            }
        }
        throw lastError ?: IllegalStateException("RetryDecorator: unreachable")
    }
}
