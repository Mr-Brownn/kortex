package io.kortex.tool

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Declarative JSON-Schema for a tool input. Mirrors the minimal subset accepted by
 * OpenAI, Anthropic, and Gemini native function-calling APIs.
 *
 * Build schemas fluently:
 *
 * ```kotlin
 * val schema = objectSchema {
 *     property("city", stringSchema("City name, e.g. 'Paris'"), required = true)
 *     property("units", stringSchema("Temperature units", enum = listOf("c", "f")))
 * }
 * ```
 */
@Serializable
data class ToolParameters(
    val type: String = "object",
    val properties: JsonObject = JsonObject(emptyMap()),
    val required: List<String> = emptyList(),
    val additionalProperties: Boolean = false,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("type", type)
        put("properties", properties)
        put("required", buildJsonArray { required.forEach { add(it) } })
        put("additionalProperties", additionalProperties)
    }
}

/**
 * A single field schema inside a [ToolParameters.properties] map.
 * Not a full JSON-schema — just what function-calling APIs actually consume.
 */
fun stringSchema(
    description: String? = null,
    enum: List<String>? = null,
): JsonObject = buildJsonObject {
    put("type", "string")
    description?.let { put("description", it) }
    enum?.let { put("enum", buildJsonArray { it.forEach { v -> add(v) } }) }
}

fun numberSchema(description: String? = null): JsonObject = buildJsonObject {
    put("type", "number")
    description?.let { put("description", it) }
}

fun integerSchema(description: String? = null): JsonObject = buildJsonObject {
    put("type", "integer")
    description?.let { put("description", it) }
}

fun booleanSchema(description: String? = null): JsonObject = buildJsonObject {
    put("type", "boolean")
    description?.let { put("description", it) }
}

fun arraySchema(items: JsonObject, description: String? = null): JsonObject = buildJsonObject {
    put("type", "array")
    put("items", items)
    description?.let { put("description", it) }
}

/** DSL builder for an `object`-typed [ToolParameters] schema. */
class ObjectSchemaBuilder {
    private val props = mutableMapOf<String, JsonElement>()
    private val requiredList = mutableListOf<String>()

    fun property(name: String, schema: JsonObject, required: Boolean = false) {
        props[name] = schema
        if (required) requiredList += name
    }

    internal fun build() = ToolParameters(
        properties = JsonObject(props),
        required = requiredList.toList(),
    )
}

fun objectSchema(block: ObjectSchemaBuilder.() -> Unit): ToolParameters =
    ObjectSchemaBuilder().apply(block).build()

/**
 * A tool the LLM can call via native function-calling. A [Tool] can be promoted
 * to a [ToolSpec] by providing a JSON-schema via [Tool.parametersSchema].
 */
data class ToolSpec(
    val name: String,
    val description: String,
    val parameters: ToolParameters,
)

/** A single tool call emitted by the model. */
@Serializable
data class ToolCall(
    val id: String,
    val name: String,
    /** Raw JSON arguments as emitted by the model. */
    val argumentsJson: String,
)

/** Result of executing a [ToolCall]. */
data class ToolCallResult(
    val toolCallId: String,
    val name: String,
    val output: String,
    val isError: Boolean = false,
)
