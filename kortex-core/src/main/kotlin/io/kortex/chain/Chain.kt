package io.kortex.chain

import io.kortex.error.KortexError
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

/**
 * Core chain abstraction. A chain takes typed inputs, runs some
 * logic (usually involving an LLM), and produces outputs.
 *
 * **Legacy** — use [TypedChain] for type-safe pipelines.
 * This base interface is intentionally kept untyped for maximum
 * flexibility in routers and dynamic chain assembly.
 */
interface Chain {
    val inputKeys: List<String>
    val outputKeys: List<String>
    suspend fun run(inputs: Map<String, Any>): Map<String, Any>
}

/** Convenience: single-string in, single-string out. */
suspend fun Chain.invoke(input: String): String {
    val result = run(mapOf("input" to input))
    return result["output"]?.toString() ?: ""
}

/** Pipe operator: chain1 pipe chain2 → SequentialChain([chain1, chain2]) */
infix fun Chain.pipe(next: Chain): Chain = SequentialChain(listOf(this, next))

// ══════════════════════════════════════════════════════════════════════════════
//  TYPE-SAFE GENERIC CHAIN (Recommendation #1)
// ══════════════════════════════════════════════════════════════════════════════

/**
 * A strongly-typed, single-input / single-output chain.
 *
 * Unlike [Chain] which operates on [Map<String, Any>], [TypedChain]
 * carries the input and output types at compile time, eliminating
 * runtime [ClassCastException]s when composing pipelines.
 *
 * ```kotlin
 * val typed = chainAdapter { extract: ExtractCity >>
 *     "city" to { it["city"] as String }
 *     "weather" to { it["weather"] as Int }
 * }
 * val result: WeatherResponse = typed.run(input)   // compile-time type!
 * ```
 */
interface TypedChain<Input, Output> {
    suspend fun run(input: Input): Output

    suspend operator fun invoke(input: Input): Output = run(input)

    /** Compose: `this → next` building a new typed chain. */
    fun <B> then(next: TypedChain<Output, B>): TypedChain<Input, B> =
        object : TypedChain<Input, B> {
            override suspend fun run(input: Input): B =
                next.run(this@TypedChain.run(input))
        }

    /** Alias for [then]. */
    infix fun <B> pipe(next: TypedChain<Output, B>): TypedChain<Input, B> = then(next)

    /** Retry with exponential backoff. */
    fun withRetry(
        maxRetries: Int = 3,
        baseDelayMs: Long = 200L,
    ): TypedChain<Input, Output> = RetryDecorator(this, maxRetries, baseDelayMs)

    /** Fallback: when this chain throws [KortexError], run [fallback]. */
    fun fallbackWith(fallback: TypedChain<Input, Output>): TypedChain<Input, Output> =
        object : TypedChain<Input, Output> {
            override suspend fun run(input: Input): Output =
                try {
                    this@TypedChain.run(input)
                } catch (e: KortexError) {
                    fallback.run(input)
                }
        }

    /** Batch execution in parallel. */
    suspend fun batch(inputs: List<Input>): List<Output> =
        withContext(Dispatchers.IO) {
            inputs.map { item ->
                async { run(item) }
            }.map { it.await() }
        }

    companion object {
        fun <I, O> of(block: suspend (I) -> O): TypedChain<I, O> =
            object : TypedChain<I, O> {
                override suspend fun run(input: I): O = block(input)
            }

        fun <T> identity(): TypedChain<T, T> = of { it }
    }
}
