package io.kortex.graph

import io.kortex.chain.TypedChain
import io.kortex.error.KortexError
import io.kortex.core.Kortex

/**
 * LangGraph-style state-machine orchestration (Recommendation #8).
 *
 * A graph is composed of [Node]s (typed chains) connected by [Edge]s.
 * The [State] keeps track of variables between nodes.
 *
 * Usage:
 * ```kotlin
 * val graph = graph<String, String> {
 *     node("extract") { input ->
 *         // extract entities from input
 *         mapOf("entities" to listOf("AAPL"), "next" to "enrich")
 *     }
 *     node("enrich") { state ->
 *         // enrich with DB lookups
 *         mapOf("output" to "Apple Inc. is a tech company...", "next" to END)
 *     }
 *     condition("route") { state ->
 *         if ((state["entities"] as List<*>).size > 0) "enrich" else "summarize"
 *     }
 * }
 *
 * val result = graph.run("Tell me about Apple")
 * ```
 */

/** Sentinel value marking end of the graph. */
const val END = "__END__"

/**
 * A typed graph / state-machine.
 */
class GraphChain<Input, Output>(
    private val nodes: Map<String, TypedChain<GraphState, GraphState>>,
    private val entryPoint: String,
    private val conditions: Map<String, (GraphState) -> String>,
) : TypedChain<Input, Output> {

    override suspend fun run(input: Input): Output {
        val state = GraphState().apply { set("__input__", input) }
        var current = entryPoint

        while (current != END) {
            val node = nodes[current]
                ?: throw KortexError.Validation("Unknown node: $current")

            val result = try {
                node.run(state.snapshot())
            } catch (e: KortexError) {
                Kortex.log("GraphChain", "Node $current failed: ${e.message}")
                throw e
            }

            // Merge result into state
            state.merge(result)

            // Determine next node
            current = result["__next__"] as? String
                ?: conditions[current]?.invoke(state)
                ?: END
        }

        @Suppress("UNCHECKED_CAST")
        return state["__output__"] as Output
    }
}

/**
 * Mutable state bag that flows through every node in a [GraphChain].
 */
class GraphState(private val data: MutableMap<String, Any?> = mutableMapOf()) {
    operator fun get(key: String): Any? = data[key]
    operator fun set(key: String, value: Any?) { data[key] = value }
    fun getString(key: String) = get(key)?.toString()
    fun getList(key: String) = get(key) as? List<*>
    fun getMap(key: String) = get(key) as? Map<*, *>

    /** Returns a shallow snapshot — nodes can only modify explicit keys. */
    fun snapshot(): GraphState = GraphState(data.toMutableMap())

    /** Merge another [GraphState] into this one (non-destructive). */
    fun merge(other: GraphState) {
        other.data.forEach { (k, v) -> data[k] = v }
    }
}

/**
 * DSL builder for [GraphChain].
 */
class GraphBuilder<Input, Output> {
    private val nodes = mutableMapOf<String, TypedChain<GraphState, GraphState>>()
    private var entryPoint: String? = null
    private val conditions = mutableMapOf<String, (GraphState) -> String>()

    fun startAt(nodeName: String) { entryPoint = nodeName }

    /** Add a node that processes state and returns a new state. */
    fun node(name: String, block: suspend (GraphState) -> GraphState) {
        // Lift block into a TypedChain
        nodes[name] = TypedChain.of { state ->
            block(state.snapshot())
        }
    }

    /** Add a conditional branch. */
    fun condition(name: String, block: (GraphState) -> String) {
        conditions[name] = block
    }

    /** Convenience: single-input chain as a node (ignores state, reads ["__input__"]). */
    fun <T> node(name: String, chain: TypedChain<Any?, T>) {
        nodes[name] = TypedChain.of { state: GraphState ->
            val input = state["__input__"]
            @Suppress("UNCHECKED_CAST")
            val result = chain.run(input as Input)
            state["__output__"] = result
            state
        }
    }

    fun build(): GraphChain<Input, Output> =
        GraphChain(nodes, entryPoint ?: error("Graph: define an entry point with startAt()"), conditions)
}

/** Top-level DSL entry. */
fun <I, O> graph(block: GraphBuilder<I, O>.() -> Unit): GraphChain<I, O> =
    GraphBuilder<I, O>().apply(block).build()
