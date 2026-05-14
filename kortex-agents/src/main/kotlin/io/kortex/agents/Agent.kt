package io.kortex.agents

import io.kortex.tool.Tool

/**
 * An agent is a chain-like construct that can use tools
 * to iteratively answer a query.
 */
interface Agent {
    val tools: List<Tool>
    val maxIterations: Int
    suspend fun run(input: String): AgentResult
}

data class AgentResult(
    val output: String,
    val steps: List<AgentStep>,
    val iterations: Int,
)

data class AgentStep(
    val thought: String,
    val action: String,
    val actionInput: String,
    val observation: String,
)
