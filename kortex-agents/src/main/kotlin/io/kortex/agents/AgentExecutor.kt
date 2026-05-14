package io.kortex.agents

import io.kortex.core.Kortex
import io.kortex.llm.ChatMessage
import io.kortex.llm.LLM
import io.kortex.memory.Memory
import io.kortex.tool.Tool

/**
 * Executes a ReAct-style agent loop.
 *
 * Pattern per iteration:
 *   Thought: <what to do>
 *   Action: <tool name>
 *   Action Input: <tool input>
 *   Observation: <tool result>
 *   ... repeat until ...
 *   Final Answer: <answer>
 */
class AgentExecutor(
    private val llm: LLM,
    override val tools: List<Tool>,
    private val memory: Memory? = null,
    override val maxIterations: Int = 8,
    private val verbose: Boolean = Kortex.debugLogging,
) : Agent {

    override suspend fun run(input: String): AgentResult {
        val steps = mutableListOf<AgentStep>()
        val scratchpad = StringBuilder()
        val systemPrompt = buildSystemPrompt()

        for (i in 0 until maxIterations) {
            val messages = buildMessages(systemPrompt, input, scratchpad.toString())
            val response = llm.chat(messages).text

            if (verbose) Kortex.log("Agent", "Iteration ${i + 1}:\n$response")

            // Check for final answer
            if ("Final Answer:" in response) {
                val answer = response.substringAfter("Final Answer:").trim()
                memory?.addUserMessage(input)
                memory?.addAssistantMessage(answer)
                return AgentResult(answer, steps, i + 1)
            }

            // Parse thought/action
            val thought = response.substringAfter("Thought:").substringBefore("Action:").trim()
            val action = response.substringAfter("Action:").substringBefore("Action Input:").trim()
            val actionInput = response.substringAfter("Action Input:").trim().let {
                it.substringBefore("\n").trim()
            }

            // Execute tool
            val tool = tools.find { it.name.equals(action, ignoreCase = true) }
            val observation = tool?.execute(actionInput)?.output
                ?: "Tool '$action' not found. Available: ${tools.map { it.name }}"

            if (verbose) Kortex.log("Agent", "Tool=$action | Input=$actionInput | Obs=$observation")

            steps.add(AgentStep(thought, action, actionInput, observation))

            scratchpad.appendLine("Thought: $thought")
            scratchpad.appendLine("Action: $action")
            scratchpad.appendLine("Action Input: $actionInput")
            scratchpad.appendLine("Observation: $observation")
        }

        return AgentResult(
            output = "Agent reached max iterations without a final answer.",
            steps = steps,
            iterations = maxIterations,
        )
    }

    private fun buildSystemPrompt(): String = buildString {
        appendLine("You are a helpful AI assistant with access to the following tools:")
        appendLine()
        tools.forEach { appendLine(it.toPromptString()) }
        appendLine()
        appendLine("Use this EXACT format for every response until you have the final answer:")
        appendLine()
        appendLine("Thought: <your reasoning>")
        appendLine("Action: <tool name exactly as listed>")
        appendLine("Action Input: <input to pass to the tool>")
        appendLine("Observation: <tool result will be filled in>")
        appendLine()
        appendLine("When you have enough information to answer:")
        appendLine("Thought: I now know the answer.")
        appendLine("Final Answer: <your complete response>")
    }

    private fun buildMessages(system: String, input: String, scratchpad: String): List<ChatMessage> =
        buildList {
            add(ChatMessage.System(system))
            memory?.getHistory()?.let { addAll(it) }
            add(ChatMessage.User(buildString {
                appendLine(input)
                if (scratchpad.isNotBlank()) {
                    appendLine()
                    appendLine("Previous steps:")
                    appendLine(scratchpad)
                    appendLine("Continue from where you left off.")
                }
            }))
        }
}
