package io.kortex.rag.vectorstore

/**
 * SQL-like metadata filter for [VectorStore.similaritySearch].
 *
 * ```kotlin
 * val filter = MetadataFilter.eq("source", "refund_policy.pdf")
 * val results = store.similaritySearch("refund?", k = 5, filter = filter)
 * ```
 */
interface MetadataFilter {
    fun match(metadata: Map<String, String>): Boolean

    companion object {
        fun eq(key: String, value: String): MetadataFilter = EqFilter(key, value)
        fun ne(key: String, value: String): MetadataFilter = NotEqFilter(key, value)
        fun contains(key: String, value: String): MetadataFilter = ContainsFilter(key, value)
        fun and(vararg filters: MetadataFilter): MetadataFilter = AndFilter(filters.toList())
        fun or(vararg filters: MetadataFilter): MetadataFilter = OrFilter(filters.toList())
        fun any(): MetadataFilter = object : MetadataFilter {
            override fun match(metadata: Map<String, String>) = true
        }
    }
}

/* ── Concrete implementations ─────────────────────────────────────────── */

private class EqFilter(val key: String, val value: String) : MetadataFilter {
    override fun match(metadata: Map<String, String>) = metadata[key] == value
}

private class NotEqFilter(val key: String, val value: String) : MetadataFilter {
    override fun match(metadata: Map<String, String>) = metadata[key] != value
}

private class ContainsFilter(val key: String, val value: String) : MetadataFilter {
    override fun match(metadata: Map<String, String>) =
        metadata[key]?.contains(value) ?: false
}

private class AndFilter(val filters: List<MetadataFilter>) : MetadataFilter {
    override fun match(metadata: Map<String, String>) =
        filters.all { it.match(metadata) }
}

private class OrFilter(val filters: List<MetadataFilter>) : MetadataFilter {
    override fun match(metadata: Map<String, String>) =
        filters.any { it.match(metadata) }
}
