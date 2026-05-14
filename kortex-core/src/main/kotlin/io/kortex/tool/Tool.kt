package io.kortex.tool

/**
 * Result of a tool execution.
 */
data class ToolResult(
    val output: String,
    val isError: Boolean = false
)

/**
 * Base class for all Kortex tools.
 *
 * Implement [name], [description], and [execute].
 * The [description] is injected into the agent prompt so be descriptive.
 *
 * For **native function-calling** (OpenAI / Anthropic / Gemini), also override
 * [parametersSchema] to describe the structured input schema. Tools without a
 * schema still work via string-based ReAct agents.
 */
abstract class Tool {
    abstract val name: String
    abstract val description: String

    /**
     * Structured parameter schema for native function-calling. Default: a single
     * free-form `input: string` property — compatible with any LLM that supports
     * function calling even if you haven't described your tool precisely.
     *
     * Override when you have typed inputs:
     *
     * ```kotlin
     * override val parametersSchema = objectSchema {
     *     property("city", stringSchema("City name"), required = true)
     * }
     * ```
     */
    open val parametersSchema: ToolParameters = objectSchema {
        property("input", stringSchema("Input to the tool"), required = true)
    }

    abstract suspend fun execute(input: String): ToolResult

    /** Returns the tool's native function-calling spec. */
    fun toSpec(): ToolSpec = ToolSpec(name, description, parametersSchema)

    fun toPromptString(): String = "- $name: $description"

    protected fun success(output: String) = ToolResult(output, isError = false)
    protected fun error(msg: String) = ToolResult(msg, isError = true)
}
