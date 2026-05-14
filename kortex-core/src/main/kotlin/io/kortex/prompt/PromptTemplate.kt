package io.kortex.prompt

/**
 * Simple string template with {variable} substitution.
 *
 * Usage:
 *   val t = PromptTemplate.from("Translate {text} to {language}")
 *   val p = t.format("text" to "Hello", "language" to "French")
 */
class PromptTemplate(
    val template: String,
    val inputVariables: List<String> = emptyList()
) {
    fun format(variables: Map<String, String>): String =
        variables.entries.fold(template) { acc, (k, v) -> acc.replace("{$k}", v) }

    fun format(vararg pairs: Pair<String, String>): String = format(mapOf(*pairs))

    companion object {
        fun from(template: String): PromptTemplate {
            val vars = Regex("\\{(\\w+)\\}").findAll(template).map { it.groupValues[1] }.toList()
            return PromptTemplate(template, vars)
        }
    }
}
