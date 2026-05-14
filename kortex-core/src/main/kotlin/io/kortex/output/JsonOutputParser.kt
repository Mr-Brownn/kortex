package io.kortex.output

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

class JsonOutputParser : OutputParser<JsonObject> {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override val formatInstructions =
        "Return ONLY valid JSON. No markdown, no backticks, no explanation."

    override fun parse(text: String): JsonObject {
        val cleaned = text
            .replace(Regex("```json\\s*"), "")
            .replace(Regex("```\\s*"), "")
            .trim()
        return json.parseToJsonElement(cleaned) as JsonObject
    }
}
