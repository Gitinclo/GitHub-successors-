package com.example.core

data class ExtractedSymbol(
    val name: String,
    val kind: String,
    val lineNumber: Int,
    val signature: String
)

object SymbolIndexer {
    private val patterns = listOf(
        "CLASS" to Regex("""^\s*(?:public|private|internal|export|abstract|sealed|data|open|final|pub)?\s*(?:class|struct|record|enum)\s+([A-Za-z_][A-Za-z0-9_]*)"""),
        "INTERFACE" to Regex("""^\s*(?:public|private|internal|export|pub)?\s*(?:interface|trait|protocol)\s+([A-Za-z_][A-Za-z0-9_]*)"""),
        "FUNCTION" to Regex("""^\s*(?:public|private|internal|protected|export|async|suspend|override|pub|static)?\s*(?:fun|fn|def|function|func)\s+([A-Za-z_][A-Za-z0-9_]*)"""),
        "OBJECT" to Regex("""^\s*(?:public|private|internal)?\s*(?:object|module|namespace|type)\s+([A-Za-z_][A-Za-z0-9_]*)""")
    )

    fun extractSymbols(content: String): List<ExtractedSymbol> {
        val results = mutableListOf<ExtractedSymbol>()
        content.lines().forEachIndexed { index, line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("//") || trimmed.startsWith("#") || trimmed.startsWith("*")) {
                return@forEachIndexed
            }
            for ((kind, regex) in patterns) {
                val match = regex.find(line)
                if (match != null) {
                    val symbolName = match.groupValues[1]
                    results.add(
                        ExtractedSymbol(
                            name = symbolName,
                            kind = kind,
                            lineNumber = index + 1,
                            signature = trimmed.take(120)
                        )
                    )
                    break
                }
            }
        }
        return results.take(150)
    }
}
