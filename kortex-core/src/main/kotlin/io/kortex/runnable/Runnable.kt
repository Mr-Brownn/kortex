package io.kortex.runnable

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

/**
 * LCEL-style composable unit. Every chain, prompt, parser, or LLM call can be expressed
 * as a `Runnable<In, Out>`. Compose with [pipe] / [then] / [parallel].
 *
 * Basic usage:
 * ```kotlin
 * val pipeline: Runnable<String, List<String>> =
 *     promptTemplate
 *         .then(llm)
 *         .then(listOutputParser)
 *
 * val items = pipeline.invoke("Give me three fruits")
 * ```
 *
 * Parallel fan-out:
 * ```kotlin
 * val both = Runnable.parallel(
 *     "en" to englishChain,
 *     "fr" to frenchChain,
 * )
 * val result: Map<String, String> = both.invoke("Hello")
 * ```
 */
fun interface Runnable<In, Out> {
    suspend fun invoke(input: In): Out

    /** Sequential composition: `this \u2192 next`. */
    fun <Next> then(next: Runnable<Out, Next>): Runnable<In, Next> =
        Runnable { next.invoke(this.invoke(it)) }

    /** Alias for [then]. Mirrors Python LCEL's `|` pipe. */
    fun <Next> pipe(next: Runnable<Out, Next>): Runnable<In, Next> = then(next)

    /** Attach a fallback: if `this` throws, run [fallback] with the same input. */
    fun fallback(fallback: Runnable<In, Out>): Runnable<In, Out> = Runnable { input ->
        runCatching { this.invoke(input) }.getOrElse { fallback.invoke(input) }
    }

    /** Retry on exception with exponential backoff. */
    fun retry(
        times: Int = 3,
        initialDelayMs: Long = 200,
        factor: Double = 2.0,
    ): Runnable<In, Out> = Runnable { input ->
        var delayMs = initialDelayMs
        var lastError: Throwable? = null
        repeat(times) { attempt ->
            runCatching { return@Runnable this.invoke(input) }.onFailure {
                lastError = it
                if (attempt < times - 1) {
                    delay(delayMs)
                    delayMs = (delayMs * factor).toLong()
                }
            }
        }
        throw lastError ?: IllegalStateException("retry: unreachable")
    }

    companion object {
        /** Lift a plain function into a [Runnable]. */
        fun <A, B> of(f: suspend (A) -> B): Runnable<A, B> = Runnable { f(it) }

        /** Identity runnable — passes the input through unchanged. */
        fun <A> passthrough(): Runnable<A, A> = Runnable { it }

        /**
         * Fan-out: invoke every named branch in parallel with the same input and
         * return the results keyed by branch name.
         */
        fun <In, Out> parallel(
            vararg branches: Pair<String, Runnable<In, Out>>,
        ): Runnable<In, Map<String, Out>> = Runnable { input ->
            coroutineScope {
                branches
                    .map { (k, r) -> k to async { r.invoke(input) } }
                    .map { (k, d) -> k to d.await() }
                    .toMap()
            }
        }

        /**
         * Conditional routing. Evaluates [predicates] top-to-bottom; the first matching
         * branch runs. [default] runs if none match.
         */
        fun <In, Out> branch(
            vararg predicates: Pair<(In) -> Boolean, Runnable<In, Out>>,
            default: Runnable<In, Out>,
        ): Runnable<In, Out> = Runnable { input ->
            val match = predicates.firstOrNull { it.first(input) }?.second
            (match ?: default).invoke(input)
        }

        /** Batch-invoke [items] in parallel. */
        suspend fun <In, Out> Runnable<In, Out>.batch(items: List<In>): List<Out> =
            coroutineScope { items.map { async { invoke(it) } }.awaitAll() }
    }
}
