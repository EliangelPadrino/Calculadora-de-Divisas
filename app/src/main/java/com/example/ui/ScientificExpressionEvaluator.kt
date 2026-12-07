package com.example.ui

import kotlin.math.E
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Recursive descent parser and evaluator supporting basic arithmetic
 * and scientific functions (sin, cos, tan, ln, log, √, ^, π, e).
 */
object ScientificExpressionEvaluator {

    val SCIENTIFIC_FUNCTIONS = setOf("sin", "cos", "tan", "ln", "log", "√")
    val SCIENTIFIC_CONSTANTS = setOf("π", "e")
    val SCIENTIFIC_OPERATORS = setOf("^")

    fun isScientificToken(op: String): Boolean {
        return op in SCIENTIFIC_FUNCTIONS || op in SCIENTIFIC_CONSTANTS || op in SCIENTIFIC_OPERATORS
    }

    /**
     * Evaluates a list of tokens where numbers are [Double] and operators/functions/constants are [String].
     * Implicit multiplication is automatically inserted where appropriate.
     *
     * @param rawTokens List containing [Double] values and [String] tokens (`+`, `-`, `×`, `÷`, `^`, `(`, `)`, `sin`, `cos`, `tan`, `ln`, `log`, `√`, `π`, `e`).
     * @param isDegreeMode If true, trigonometric functions interpret input in degrees; otherwise radians.
     * @return The evaluated [Double], or [Double.NaN] on domain/syntax error (e.g. sqrt of negative, div by zero).
     */
    fun evaluate(rawTokens: List<Any>, isDegreeMode: Boolean = true): Double {
        if (rawTokens.isEmpty()) return 0.0

        val normalized = insertImplicitMultiplication(rawTokens)
        val parser = Parser(normalized, isDegreeMode)
        return parser.parse()
    }

    private fun insertImplicitMultiplication(tokens: List<Any>): List<Any> {
        val result = mutableListOf<Any>()
        for (token in tokens) {
            if (result.isNotEmpty()) {
                val prev = result.last()
                val prevEndsValue = prev is Double || prev == ")" || prev in SCIENTIFIC_CONSTANTS
                val currStartsValue = token is Double || token == "(" || token in SCIENTIFIC_FUNCTIONS || token in SCIENTIFIC_CONSTANTS
                if (prevEndsValue && currStartsValue) {
                    result.add("×")
                }
            }
            result.add(token)
        }
        return result
    }

    private class Parser(
        private val tokens: List<Any>,
        private val isDegreeMode: Boolean
    ) {
        private var pos = 0

        private fun peek(): Any? = if (pos < tokens.size) tokens[pos] else null
        private fun consume(): Any? = if (pos < tokens.size) tokens[pos++] else null

        fun parse(): Double {
            if (tokens.isEmpty()) return 0.0
            return try {
                val value = expr()
                if (value.isNaN() || value.isInfinite()) Double.NaN else cleanPrecisionNoise(value)
            } catch (_: Exception) {
                Double.NaN
            }
        }

        // expr = term (( "+" | "-" ) term)*
        private fun expr(): Double {
            var value = term()
            while (true) {
                val next = peek()
                if (next == "+" || next == "-") {
                    consume()
                    // Handle trailing operator gracefully while user is typing (e.g., "5 +")
                    if (peek() == null) break
                    val nextTerm = term()
                    value = if (next == "+") value + nextTerm else value - nextTerm
                } else {
                    break
                }
            }
            return value
        }

        // term = unary (( "×" | "÷" ) unary)*
        private fun term(): Double {
            var value = unary()
            while (true) {
                val next = peek()
                if (next == "×" || next == "÷") {
                    consume()
                    // Handle trailing operator gracefully while user is typing (e.g., "5 ×")
                    if (peek() == null) break
                    val nextFactor = unary()
                    if (next == "×") {
                        value *= nextFactor
                    } else {
                        if (nextFactor == 0.0) return Double.NaN
                        value /= nextFactor
                    }
                } else {
                    break
                }
            }
            return value
        }

        // unary = ( "+" | "-" ) unary | power
        private fun unary(): Double {
            val next = peek()
            if (next == "-") {
                consume()
                if (peek() == null) return 0.0
                return -unary()
            }
            if (next == "+") {
                consume()
                if (peek() == null) return 0.0
                return unary()
            }
            return power()
        }

        // power = primary ( "^" unary )?  (right-associative)
        private fun power(): Double {
            val base = primary()
            if (peek() == "^") {
                consume()
                // Handle trailing "^" gracefully while user is typing
                if (peek() == null) return base
                val exponent = unary()
                return base.pow(exponent)
            }
            return base
        }

        // primary = NUMBER | CONSTANT | FUNCTION "(" expr ")" | FUNCTION unary | "(" expr ")"
        private fun primary(): Double {
            val next = peek() ?: return 0.0

            if (next is Double) {
                consume()
                return next
            }

            if (next == "π") {
                consume()
                return PI
            }

            if (next == "e") {
                consume()
                return E
            }

            if (next is String && next in SCIENTIFIC_FUNCTIONS) {
                consume()
                val arg = if (peek() == "(") {
                    consume() // consume "("
                    if (peek() == null || peek() == ")") {
                        if (peek() == ")") consume()
                        return 0.0
                    }
                    val inside = expr()
                    if (peek() == ")") {
                        consume()
                    }
                    inside
                } else {
                    if (peek() == null) return 0.0
                    unary()
                }
                return applyFunction(next, arg)
            }

            if (next == "(") {
                consume()
                if (peek() == null || peek() == ")") {
                    if (peek() == ")") consume()
                    return 0.0
                }
                val value = expr()
                if (peek() == ")") {
                    consume()
                }
                return value
            }

            // Safety fallback
            consume()
            return 0.0
        }

        private fun applyFunction(func: String, arg: Double): Double {
            if (arg.isNaN() || arg.isInfinite()) return Double.NaN
            return when (func) {
                "sin" -> {
                    val rad = if (isDegreeMode) Math.toRadians(arg) else arg
                    sin(rad)
                }
                "cos" -> {
                    val rad = if (isDegreeMode) Math.toRadians(arg) else arg
                    cos(rad)
                }
                "tan" -> {
                    if (isDegreeMode) {
                        val mod = ((arg % 180.0) + 180.0) % 180.0
                        if (abs(mod - 90.0) < 1e-9) return Double.NaN
                    } else {
                        if (abs(cos(arg)) < 1e-12) return Double.NaN
                    }
                    val rad = if (isDegreeMode) Math.toRadians(arg) else arg
                    tan(rad)
                }
                "ln" -> if (arg <= 0.0) Double.NaN else ln(arg)
                "log" -> if (arg <= 0.0) Double.NaN else log10(arg)
                "√" -> if (arg < 0.0) Double.NaN else sqrt(arg)
                else -> Double.NaN
            }
        }

        /**
         * Cleans tiny floating-point noise like sin(180°) = 1.2246e-16 -> 0.0
         * or cos(60°) = 0.5000000000000001 -> 0.5.
         */
        private fun cleanPrecisionNoise(value: Double): Double {
            if (abs(value) < 1e-12) return 0.0
            val rounded = Math.round(value * 1e10) / 1e10
            return if (abs(value - rounded) < 1e-12) rounded else value
        }
    }
}
