package io.kortex.output

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

/**
 * Parses an LLM response into a typed `@Serializable` data class via [kotlinx.serialization].
 * This is Kortex's equivalent of LangChain's `with_structured_output` / Pydantic parser.
 *
 * Usage:
 * ```kotlin
 * @Serializable data class Recipe(val title: String, val ingredients: List<String>)
 *
 * val parser = structuredOutputParser<Recipe>()
 * val chain  = SimpleChain(llm = llm, outputParser = parser,
 *                          systemPrompt = parser.formatInstructions)
 * val recipe = chain.run("input" to "pesto pasta")["output"] as Recipe
 * ```
 */
class StructuredOutputParser<T : Any>(
    private val serializer: KSerializer<T>,
    private val schemaDescription: String? = null,
) : OutputParser<T> {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    override val formatInstructions: String = buildString {
        append("Respond with a single JSON object that matches this schema:\n")
        append(schemaDescription ?: serializer.descriptor.toPrettySchema())
        append("\n\nReturn ONLY the JSON. No prose, no markdown fences, no backticks.")
    }

    override fun parse(text: String): T {
        val cleaned = text
            .replace(Regex("```json\\s*"), "")
            .replace(Regex("```\\s*"), "")
            .trim()
        // Some models wrap JSON in prose — extract the first balanced object.
        val obj = extractFirstJsonObject(cleaned) ?: cleaned
        return json.decodeFromString(serializer, obj)
    }

    private fun extractFirstJsonObject(s: String): String? {
        val start = s.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escape = false
        for (i in start until s.length) {
            val c = s[i]
            when {
                escape -> escape = false
                c == '\\' && inString -> escape = true
                c == '"' -> inString = !inString
                inString -> Unit
                c == '{' -> depth++
                c == '}' -> {
                    depth--
                    if (depth == 0) return s.substring(start, i + 1)
                }
            }
        }
        return null
    }

    private fun kotlinx.serialization.descriptors.SerialDescriptor.toPrettySchema(
        indent: String = "",
    ): String = buildString {
        append("{\n")
        for (i in 0 until elementsCount) {
            val name = getElementName(i)
            val d = getElementDescriptor(i)
            val optional = isElementOptional(i)
            append(indent).append("  \"").append(name).append("\": ")
            append(d.serialName)
            if (optional) append("  // optional")
            if (i < elementsCount - 1) append(",")
            append("\n")
        }
        append(indent).append("}")
    }
}

/** Convenience builder using a reified type parameter. */
inline fun <reified T : Any> structuredOutputParser(
    schemaDescription: String? = null,
): StructuredOutputParser<T> = StructuredOutputParser(serializer<T>(), schemaDescription)
