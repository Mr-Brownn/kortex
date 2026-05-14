package io.kortex.core

/**
 * Kortex SDK entry point — version info and global config.
 */
object Kortex {
    const val VERSION = "1.0.0"
    const val USER_AGENT = "Kortex-Android/$VERSION"

    /** Optional global debug logging. */
    var debugLogging: Boolean = false

    fun log(tag: String, message: String) {
        if (debugLogging) println("[Kortex/$tag] $message")
    }
}
