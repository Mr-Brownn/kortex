package io.kortex.providers.openai

/**
 * Model IDs accepted by the OpenAI Chat Completions API.
 *
 * Constants at the top reflect the **newest / speculative** IDs users may have access to;
 * constants in [Stable] are **battle-tested** model IDs that were shipping publicly as of
 * the most recent Kortex release. Prefer [Stable] if you need a predictable default.
 */
object OpenAIModels {
    // Newest / speculative
    const val GPT_5_5      = "gpt-5.5"
    const val GPT_5        = "gpt-5"
    const val GPT_4O       = "gpt-4o"
    const val GPT_4O_MINI  = "gpt-4o-mini"
    const val O3           = "o3"
    const val O4_MINI      = "o4-mini"

    /** Known-stable model IDs confirmed available at time of Kortex release. */
    object Stable {
        const val GPT_4O       = "gpt-4o"
        const val GPT_4O_MINI  = "gpt-4o-mini"
        const val GPT_4_TURBO  = "gpt-4-turbo"
        const val O1           = "o1"
        const val O1_MINI      = "o1-mini"
        const val O3_MINI      = "o3-mini"
    }

    /** Sensible default for new projects. */
    const val DEFAULT = Stable.GPT_4O_MINI
}
