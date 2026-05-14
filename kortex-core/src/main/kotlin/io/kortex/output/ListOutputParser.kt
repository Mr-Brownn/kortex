package io.kortex.output

class ListOutputParser(
    private val delimiter: String = "\n"
) : OutputParser<List<String>> {
    override val formatInstructions =
        "Return a list of items, one per line. No bullets, no numbering."

    override fun parse(text: String): List<String> =
        text.split(delimiter)
            .map { it.trim().removePrefix("-").removePrefix("•").trim() }
            .filter { it.isNotBlank() }
}
