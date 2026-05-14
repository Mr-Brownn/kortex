package io.kortex.providers.anthropic

/**
 * Anthropic Claude model IDs.
 *
 * The top-level constants reflect the newest models users may have early access to;
 * [Stable] contains IDs that were publicly GA at the time of the most recent Kortex release.
 */
object AnthropicModels {
    // Newest / preview
    const val CLAUDE_OPUS_4_7   = "claude-opus-4-7"
    const val CLAUDE_SONNET_4_6 = "claude-sonnet-4-6"
    const val CLAUDE_OPUS_4_6   = "claude-opus-4-6"
    const val CLAUDE_HAIKU_4_5  = "claude-haiku-4-5-20251001"

    // Convenience aliases to the current flagship of each tier
    const val CLAUDE_OPUS   = CLAUDE_OPUS_4_7
    const val CLAUDE_SONNET = CLAUDE_SONNET_4_6
    const val CLAUDE_HAIKU  = CLAUDE_HAIKU_4_5

    /** Known-stable model IDs confirmed available at time of Kortex release. */
    object Stable {
        const val CLAUDE_3_5_SONNET    = "claude-3-5-sonnet-20241022"
        const val CLAUDE_3_5_HAIKU     = "claude-3-5-haiku-20241022"
        const val CLAUDE_3_OPUS        = "claude-3-opus-20240229"
        const val CLAUDE_3_SONNET      = "claude-3-sonnet-20240229"
        const val CLAUDE_3_HAIKU       = "claude-3-haiku-20240307"
    }

    /** Sensible default for new projects. */
    const val DEFAULT = Stable.CLAUDE_3_5_SONNET
}
