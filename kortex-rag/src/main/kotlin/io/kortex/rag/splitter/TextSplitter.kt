package io.kortex.rag.splitter

import io.kortex.rag.document.Document

interface TextSplitter {
    fun split(document: Document): List<Document>
    fun splitAll(documents: List<Document>): List<Document> =
        documents.flatMap { split(it) }
}
