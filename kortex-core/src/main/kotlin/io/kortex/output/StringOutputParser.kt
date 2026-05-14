package io.kortex.output

class StringOutputParser : OutputParser<String> {
    override val formatInstructions = "Respond with plain text."
    override fun parse(text: String): String = text.trim()
}
