package io.kortex.providers.gemini

/**
 * Google Gemini model IDs for the Generative Language API (v1beta).
 *
 * Top-level constants reflect preview/new models; [Stable] contains model IDs
 * that were GA at the time of the most recent Kortex release.
 */
object GeminiModels {
    // Newest / preview
    const val GEMINI_3_1_PRO         = "gemini-3.1-pro-preview"
    const val GEMINI_3_FLASH         = "gemini-3-flash-preview"
    const val GEMINI_3_1_FLASH_LITE  = "gemini-3.1-flash-lite"
    const val GEMINI_2_5_PRO         = "gemini-2.5-pro"
    const val GEMINI_2_5_FLASH       = "gemini-2.5-flash"

    /** Known-stable model IDs confirmed available at time of Kortex release. */
    object Stable {
        const val GEMINI_2_0_FLASH       = "gemini-2.0-flash"
        const val GEMINI_2_0_FLASH_LITE  = "gemini-2.0-flash-lite"
        const val GEMINI_1_5_PRO         = "gemini-1.5-pro"
        const val GEMINI_1_5_FLASH       = "gemini-1.5-flash"
        const val GEMINI_1_5_FLASH_8B    = "gemini-1.5-flash-8b"
    }

    /** Sensible default for new projects. */
    const val DEFAULT = Stable.GEMINI_1_5_FLASH
}
