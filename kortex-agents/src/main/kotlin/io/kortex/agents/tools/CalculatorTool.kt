package io.kortex.agents.tools

import io.kortex.tool.Tool
import io.kortex.tool.ToolResult
import kotlin.math.*

/**
 * Evaluates mathematical expressions — Android-safe (no `javax.script`).
 *
 * Supported:
 *   - Binary ops: `+`, `-`, `*`, `/`, `%`, `^` (power)
 *   - Unary `+`, `-`
 *   - Parentheses
 *   - Functions: `sqrt`, `abs`, `ln`, `log`, `log2`, `exp`,
 *                `sin`, `cos`, `tan`, `asin`, `acos`, `atan`,
 *                `floor`, `ceil`, `round`, `min`, `max`, `pow`
 *   - Constants: `pi`, `e`
 *
 * Example inputs:
 *   `"2 * (3 + 4) / 7"`   → `2.0`
 *   `"sqrt(16) + sin(pi)"` → `4.0`
 *   `"pow(2, 10)"`        → `1024.0`
 */
class CalculatorTool : Tool() {
    override val name = "calculator"
    override val description =
        "Evaluates mathematical expressions. Supports +, -, *, /, %, ^, parentheses, " +
        "and functions: sqrt, abs, ln, log, log2, exp, sin, cos, tan, asin, acos, atan, " +
        "floor, ceil, round, min, max, pow. Constants: pi, e. " +
        "Input: a valid math expression string."

    override suspend fun execute(input: String): ToolResult = runCatching {
        val value = Evaluator(input).parse()
        // Pretty print integers without decimal point
        val out = if (value == value.toLong().toDouble() && abs(value) < 1e15) {
            value.toLong().toString()
        } else {
            value.toString()
        }
        success(out)
    }.getOrElse { error("Calculator error: ${it.message}") }

    // ── Recursive-descent parser (Pratt-style) ──────────────────────
    private class Evaluator(private val src: String) {
        private var pos = 0

        fun parse(): Double {
            val result = parseExpression()
            skipWs()
            if (pos < src.length) throw IllegalArgumentException("Unexpected '${src[pos]}' at position $pos")
            return result
        }

        private fun parseExpression(): Double {
            var left = parseTerm()
            while (true) {
                skipWs()
                when {
                    peek('+') -> { pos++; left += parseTerm() }
                    peek('-') -> { pos++; left -= parseTerm() }
                    else -> return left
                }
            }
        }

        private fun parseTerm(): Double {
            var left = parseFactor()
            while (true) {
                skipWs()
                when {
                    peek('*') -> { pos++; left *= parseFactor() }
                    peek('/') -> { pos++; left /= parseFactor() }
                    peek('%') -> { pos++; left %= parseFactor() }
                    else -> return left
                }
            }
        }

        private fun parseFactor(): Double {
            var base = parseUnary()
            skipWs()
            // Right-associative exponent
            if (peek('^')) { pos++; base = base.pow(parseFactor()) }
            return base
        }

        private fun parseUnary(): Double {
            skipWs()
            return when {
                peek('+') -> { pos++; parseUnary() }
                peek('-') -> { pos++; -parseUnary() }
                else -> parsePrimary()
            }
        }

        private fun parsePrimary(): Double {
            skipWs()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end of expression")
            val c = src[pos]
            return when {
                c == '(' -> {
                    pos++
                    val v = parseExpression()
                    skipWs()
                    if (!peek(')')) throw IllegalArgumentException("Missing ')' at position $pos")
                    pos++
                    v
                }
                c.isDigit() || c == '.' -> parseNumber()
                c.isLetter() || c == '_' -> parseIdentifier()
                else -> throw IllegalArgumentException("Unexpected character '$c' at position $pos")
            }
        }

        private fun parseNumber(): Double {
            val start = pos
            while (pos < src.length && (src[pos].isDigit() || src[pos] == '.')) pos++
            // Scientific notation
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            return src.substring(start, pos).toDouble()
        }

        private fun parseIdentifier(): Double {
            val start = pos
            while (pos < src.length && (src[pos].isLetterOrDigit() || src[pos] == '_')) pos++
            val name = src.substring(start, pos).lowercase()
            skipWs()
            // Constant
            if (!peek('(')) {
                return when (name) {
                    "pi"  -> PI
                    "e"   -> E
                    "tau" -> 2.0 * PI
                    "nan" -> Double.NaN
                    "inf", "infinity" -> Double.POSITIVE_INFINITY
                    else -> throw IllegalArgumentException("Unknown identifier '$name'")
                }
            }
            // Function call
            pos++ // consume '('
            val args = mutableListOf<Double>()
            skipWs()
            if (!peek(')')) {
                args += parseExpression()
                skipWs()
                while (peek(',')) { pos++; args += parseExpression(); skipWs() }
            }
            if (!peek(')')) throw IllegalArgumentException("Missing ')' for function '$name'")
            pos++
            return applyFunction(name, args)
        }

        private fun applyFunction(name: String, args: List<Double>): Double {
            fun arity1() = args.singleOrNull() ?: throw IllegalArgumentException("$name expects 1 argument")
            fun arity2(): Pair<Double, Double> {
                if (args.size != 2) throw IllegalArgumentException("$name expects 2 arguments")
                return args[0] to args[1]
            }
            return when (name) {
                "sqrt"  -> sqrt(arity1())
                "abs"   -> abs(arity1())
                "ln"    -> ln(arity1())
                "log"   -> log10(arity1())
                "log2"  -> log2(arity1())
                "log10" -> log10(arity1())
                "exp"   -> exp(arity1())
                "sin"   -> sin(arity1())
                "cos"   -> cos(arity1())
                "tan"   -> tan(arity1())
                "asin"  -> asin(arity1())
                "acos"  -> acos(arity1())
                "atan"  -> atan(arity1())
                "sinh"  -> sinh(arity1())
                "cosh"  -> cosh(arity1())
                "tanh"  -> tanh(arity1())
                "floor" -> floor(arity1())
                "ceil"  -> ceil(arity1())
                "round" -> round(arity1())
                "sign"  -> sign(arity1())
                "min"   -> arity2().let { min(it.first, it.second) }
                "max"   -> arity2().let { max(it.first, it.second) }
                "pow"   -> arity2().let { it.first.pow(it.second) }
                "atan2" -> arity2().let { atan2(it.first, it.second) }
                "hypot" -> arity2().let { hypot(it.first, it.second) }
                else -> throw IllegalArgumentException("Unknown function '$name'")
            }
        }

        private fun skipWs() { while (pos < src.length && src[pos].isWhitespace()) pos++ }
        private fun peek(c: Char) = pos < src.length && src[pos] == c
    }
}
