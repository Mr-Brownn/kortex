package io.kortex.error

/**
 * Structured error hierarchy (Recommendation #5).
 *
 * All Kortex errors extend this base class so callers can pattern-match
 * on specific failure modes and implement retries, fallbacks, or
 * user-visible messages.
 */
sealed class KortexError(message: String, cause: Throwable? = null) :
    RuntimeException(message, cause) {

    class RateLimit(message: String, val retryAfterMillis: Long) : KortexError(message)
    class Timeout(val operation: String, message: String) : KortexError(message)
    class Parsing(message: String, cause: Throwable? = null) : KortexError(message, cause)
    class ProviderError(val provider: String, message: String) : KortexError(message)
    class Validation(message: String) : KortexError(message)
}

/**
 * Wraps a [block] with Kortex-aware error conversion.
 *
 * ```kotlin
 * val result = withKortexError { llm.chat(messages) }
 * ```
 */
 inline fun <T> withKortexError(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: KortexError) {
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(
            KortexError.ProviderError(
                "unknown",
                e.message ?: e::class.simpleName ?: "unknown"
            )
        )
    }
