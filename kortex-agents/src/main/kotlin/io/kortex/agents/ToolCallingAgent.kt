package io.kortex.agents

import io.kortex.core.Kortex
import io.kortex.llm.ChatMessage
import io.kortex.llm.LLM
import io.kortex.llm.ToolCallingLLM
import io.kortex.memory.Memory
import io.kortex.tool.Tool

/**
 * An agent that uses the LLM's **native function calling** API (OpenAI / Anthropic / Gemini).
 * Much more reliable than string-parsed ReAct because tool arguments arrive pre-validated
 * as structured JSON.
 *
 * If the supplied [llm] doesn't implement [ToolCallingLLM], falls back to [AgentExecutor]
 * (the classic string ReAct loop).
 *
 * ```kotlin
 * val agent = ToolCallingAgent(
 *     llm = OpenAIProvider { apiKey = "..."; model = OpenAIModels.Stable.GPT_4O },
 *     tools = listOf(CalculatorTool(), DateTimeTool()),
 * )
 * val result = agent.run("What is 2^10 + today's day-of-week index?")
 * ```
 */
class ToolCallingAgent(
    private val llm: LLM,
    override val tools: List<Tool>,
    private val memory: Memory? = null,
    override val maxIterations: Int = 8,
    private val systemPrompt: String = "You are a helpful assistant. Use tools when appropriate.",
    private val verbose: Boolean = Kortex.debugLogging,
) : Agent {

    private val fallback: AgentExecutor? =
        if (llm !is ToolCallingLLM) AgentExecutor(llm, tools, memory, maxIterations, verbose) else null

    override suspend fun run(input: String): AgentResult {
        val toolLlm = llm as? ToolCallingLLM ?: return fallback!!.run(input)
        val specs = tools.map { it.toSpec() }
        val byName = tools.associateBy { it.name }
        val steps = mutableListOf<AgentStep>()

        val history = buildList<ChatMessage> {
            add(ChatMessage.System(systemPrompt))
            memory?.getHistory()?.let { addAll(it) }
            add(ChatMessage.User(input))
        }.toMutableList()

        for (i in 0 until maxIterations) {
            val result = toolLlm.chatWithTools(history, specs)

            if (result.toolCalls.isEmpty()) {
                val answer = result.text
                memory?.addUserMessage(input)
                memory?.addAssistantMessage(answer)
                return AgentResult(answer, steps, i + 1)
            }

            // Record assistant's tool-call turn back into history
            history += ChatMessage.Assistant(result.text, toolCalls = result.toolCalls)

            // Execute all tool calls, append their outputs
            for (call in result.toolCalls) {
                val tool = byName[call.name]
                val observation = if (tool == null) {
                    "Tool '${call.name}' not found. Available: ${byName.keys}"
                } else {
                    // Extract a reasonable string input from the argumentsJson.
                    val input = extractInput(call.argumentsJson)
                    tool.execute(input).output
                }
                if (verbose) Kortex.log("ToolCallingAgent",
                    "[$i] ${call.name}(${call.argumentsJson}) -> $observation")
                steps += AgentStep(
                    thought = result.text,
                    action = call.name,
                    actionInput = call.argumentsJson,
                    observation = observation,
                )
                history += ChatMessage.Tool(call.id, call.name, observation)
            }
        }

        return AgentResult(
            output = "Agent reached max iterations without a final answer.",
            steps = steps,
            iterations = maxIterations,
        )
    }

    /**
     * If the tool schema is the default `{"input": "..."}`, pull that out; otherwise
     * pass the raw JSON through so the tool can parse structured arguments itself.
     */
    private fun extractInput(argsJson: String): String = runCatching {
        val obj = kotlinx.serialization.json.Json.parseToJsonElement(argsJson).let {
            if (it is kotlinx.serialization.json.JsonObject) it else null
        } ?: return@runCatching argsJson
        if (obj.size == 1 && "input" in obj) {
            obj["input"]!!.let { v ->
                (v as? kotlinx.serialization.json.JsonPrimitive)?.content ?: v.toString()
            }
        } else argsJson
    }.getOrDefault(argsJson)
}
