package io.kortex.agents

import io.kortex.llm.LLM
import io.kortex.memory.Memory
import io.kortex.tool.Tool

/**
 * DSL entry point for building agents.
 *
 * ```kotlin
 * val agent = kortexAgent {
 *     llm(myProvider)
 *     tools(CalculatorTool(), DateTimeTool(), WebSearchTool())
 *     maxIterations = 6
 *     verbose = true
 * }
 * val result = agent.run("What is 15% of 3200, and what day is it today?")
 * println(result.output)
 * ```
 */
fun kortexAgent(block: AgentBuilder.() -> Unit): AgentExecutor =
    AgentBuilder().apply(block).build()

class AgentBuilder {
    private var llm: LLM? = null
    private val tools = mutableListOf<Tool>()
    private var memory: Memory? = null
    var maxIterations: Int = 8
    var verbose: Boolean = false

    fun llm(provider: LLM) { llm = provider }
    fun tools(vararg t: Tool) { tools.addAll(t) }
    fun memory(m: Memory) { memory = m }

    fun build(): AgentExecutor {
        val lm = llm ?: error("Agent: llm() must be configured.")
        return AgentExecutor(lm, tools, memory, maxIterations, verbose)
    }
}
