package io.kortex.output

interface OutputParser<out T> {
    val formatInstructions: String
    fun parse(text: String): T
}
