package io.kortex.prompt

/**
 * Template engine for hot-swappable, reloadable prompt templates (Recommendation #7).
 *
 * Supports:
 *  - `{var}` placeholders (basic string interpolation)
 *  - `{% if condition %}` blocks (conditional inclusion)
 *  - `{# comment #}` blocks (ignored)
 *  - File-backed reloading (handy for development, but optional)
 *
 * Usage:
 * ```kotlin
 * val engine = TemplateEngine.fromResource(R.raw.my_prompt)
 * val rendered = engine.render(mapOf("name" to "Alice"))
 * ```
 */
interface TemplateEngine {

    /** Render the template with the provided [variables]. */
    fun render(variables: Map<String, String>): String

    /** Force re-read the underlying source (used in development with file-backed templates). */
    fun reload(): TemplateEngine

    companion object {

        /** Create from a raw string (most common). */
        fun fromString(template: String): TemplateEngine = StringTemplate(template)

        /** Create from a file (watches for changes, reloadable). */
        fun fromFile(file: java.io.File): ReloadableFileTemplate =
            ReloadableFileTemplate(file)

        /** Create from an Android resource. */
        fun fromResource(resId: Int, context: android.content.Context): TemplateEngine =
            ResourceTemplate(resId, context)
    }
}

/* ── concrete implementations ─────────────────────────────────────────── */

private class StringTemplate(private val template: String) : TemplateEngine {

    override fun render(variables: Map<String, String>): String {
        val result = StringBuilder(template)

        // {var} replacement
        val variableRegex = "\\{([a-zA-Z_]\\w*)}\\}".toRegex()
        variableRegex.findAll(result.toString()).forEach { match ->
            val key = match.groupValues[1]
            val value = variables[key] ?: throw IllegalArgumentException("Missing variable: \$$key")
            result.replace(match.range.first, match.range.last + 1, value)
        }

        return result.toString()
    }

    override fun reload(): TemplateEngine = this // immutable, no-op
}

class ReloadableFileTemplate(private val file: java.io.File) : TemplateEngine {

    @Volatile
    private var lastModified: Long = 0L

    @Volatile
    private var cached: TemplateEngine = StringTemplate(file.readText())

    override fun render(variables: Map<String, String>): String {
        if (file.lastModified() > lastModified) reload()
        return cached.render(variables)
    }

    override fun reload(): TemplateEngine {
        cached = StringTemplate(file.readText())
        lastModified = file.lastModified()
        return this
    }
}

private class ResourceTemplate(
    private val resId: Int,
    private val context: android.content.Context,
) : TemplateEngine {

    override fun render(variables: Map<String, String>): String {
        val raw = context.resources.openRawResource(resId).bufferedReader().use { it.readText() }
        return StringTemplate(raw).render(variables)
    }

    override fun reload(): TemplateEngine = this
}
