package com.erdavia.module.level

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sqrt

/**
 * Immutable, pre-parsed arithmetic formula used by level experience curves.
 * Parsing happens only while level.yml is loaded; experience grants only evaluate the AST.
 */
class LevelFormula private constructor(
    val source: String,
    private val root: Expression,
) {

    fun evaluate(context: LevelFormulaContext): Double = root.evaluate(context)

    companion object {

        fun compile(source: String): LevelFormula {
            require(source.isNotBlank()) { "Experience formula must not be blank." }
            return LevelFormula(source, Parser(source).parse())
        }
    }

    private sealed interface Expression {
        fun evaluate(context: LevelFormulaContext): Double
    }

    private data class ConstantExpression(val value: Double) : Expression {
        override fun evaluate(context: LevelFormulaContext): Double = value
    }

    private data class VariableExpression(val name: String) : Expression {
        override fun evaluate(context: LevelFormulaContext): Double = when (name) {
            "level" -> context.level.toDouble()
            "next_level" -> (context.level + 1).toDouble()
            "minimum_level" -> context.minimumLevel.toDouble()
            "maximum_level" -> context.maximumLevel.toDouble()
            "offset" -> (context.level - context.minimumLevel).toDouble()
            "segment_offset" -> (context.level - context.segmentMinimumLevel).toDouble()
            "pi" -> Math.PI
            "e" -> Math.E
            else -> error("Unknown formula variable '$name'.")
        }
    }

    private data class UnaryExpression(
        val operator: Char,
        val operand: Expression,
    ) : Expression {
        override fun evaluate(context: LevelFormulaContext): Double = when (operator) {
            '+' -> operand.evaluate(context)
            '-' -> -operand.evaluate(context)
            else -> error("Unknown unary operator '$operator'.")
        }
    }

    private data class BinaryExpression(
        val operator: Char,
        val left: Expression,
        val right: Expression,
    ) : Expression {
        override fun evaluate(context: LevelFormulaContext): Double {
            val first = left.evaluate(context)
            val second = right.evaluate(context)
            return when (operator) {
                '+' -> first + second
                '-' -> first - second
                '*' -> first * second
                '/' -> first / second
                '%' -> first % second
                '^' -> first.pow(second)
                else -> error("Unknown binary operator '$operator'.")
            }
        }
    }

    private data class FunctionExpression(
        val name: String,
        val arguments: List<Expression>,
    ) : Expression {
        override fun evaluate(context: LevelFormulaContext): Double {
            val values = arguments.map { it.evaluate(context) }
            return when (name) {
                "abs" -> abs(values.single())
                "ceil" -> ceil(values.single())
                "floor" -> floor(values.single())
                "round" -> round(values.single())
                "sqrt" -> sqrt(values.single())
                "min" -> minOf(values[0], values[1])
                "max" -> maxOf(values[0], values[1])
                "pow" -> values[0].pow(values[1])
                else -> error("Unknown formula function '$name'.")
            }
        }
    }

    private class Parser(private val source: String) {

        private var index = 0

        fun parse(): Expression {
            val expression = parseAddition()
            skipWhitespace()
            require(index == source.length) {
                "Unexpected token '${source[index]}' at position $index in formula '$source'."
            }
            return expression
        }

        private fun parseAddition(): Expression {
            var expression = parseMultiplication()
            while (true) {
                expression = when {
                    consume('+') -> BinaryExpression('+', expression, parseMultiplication())
                    consume('-') -> BinaryExpression('-', expression, parseMultiplication())
                    else -> return expression
                }
            }
        }

        private fun parseMultiplication(): Expression {
            var expression = parseUnary()
            while (true) {
                expression = when {
                    consume('*') -> BinaryExpression('*', expression, parseUnary())
                    consume('/') -> BinaryExpression('/', expression, parseUnary())
                    consume('%') -> BinaryExpression('%', expression, parseUnary())
                    else -> return expression
                }
            }
        }

        private fun parseUnary(): Expression = when {
            consume('+') -> UnaryExpression('+', parseUnary())
            consume('-') -> UnaryExpression('-', parseUnary())
            else -> parsePower()
        }

        private fun parsePower(): Expression {
            val base = parsePrimary()
            return if (consume('^')) BinaryExpression('^', base, parseUnary()) else base
        }

        private fun parsePrimary(): Expression {
            skipWhitespace()
            require(index < source.length) { "Unexpected end of formula '$source'." }
            if (consume('(')) {
                val expression = parseAddition()
                require(consume(')')) { "Missing ')' at position $index in formula '$source'." }
                return expression
            }
            if (source[index].isDigit() || source[index] == '.') return parseNumber()
            if (source[index].isLetter() || source[index] == '_') return parseIdentifier()
            error("Unexpected token '${source[index]}' at position $index in formula '$source'.")
        }

        private fun parseNumber(): Expression {
            val start = index
            var exponent = false
            while (index < source.length) {
                val current = source[index]
                when {
                    current.isDigit() || current == '.' -> index++
                    (current == 'e' || current == 'E') && !exponent -> {
                        exponent = true
                        index++
                        if (index < source.length && source[index] in charArrayOf('+', '-')) index++
                    }
                    else -> break
                }
            }
            val token = source.substring(start, index)
            val value = token.toDoubleOrNull()
                ?: error("Invalid number '$token' at position $start in formula '$source'.")
            require(value.isFinite()) { "Formula number '$token' must be finite." }
            return ConstantExpression(value)
        }

        private fun parseIdentifier(): Expression {
            val start = index
            while (index < source.length && (source[index].isLetterOrDigit() || source[index] == '_')) index++
            val name = source.substring(start, index).lowercase()
            if (!consume('(')) {
                require(name in VARIABLES) {
                    "Unknown variable '$name' in formula '$source'. Available: ${VARIABLES.joinToString()}."
                }
                return VariableExpression(name)
            }
            val arguments = mutableListOf<Expression>()
            if (!consume(')')) {
                do arguments += parseAddition() while (consume(','))
                require(consume(')')) { "Missing ')' after function '$name' in formula '$source'." }
            }
            val arity = FUNCTION_ARITY[name]
                ?: error("Unknown function '$name' in formula '$source'. Available: ${FUNCTION_ARITY.keys.joinToString()}.")
            require(arguments.size == arity) {
                "Function '$name' requires $arity argument(s), but received ${arguments.size}."
            }
            return FunctionExpression(name, arguments)
        }

        private fun consume(expected: Char): Boolean {
            skipWhitespace()
            if (index >= source.length || source[index] != expected) return false
            index++
            return true
        }

        private fun skipWhitespace() {
            while (index < source.length && source[index].isWhitespace()) index++
        }

        companion object {
            private val VARIABLES = setOf(
                "level",
                "next_level",
                "minimum_level",
                "maximum_level",
                "offset",
                "segment_offset",
                "pi",
                "e",
            )
            private val FUNCTION_ARITY = linkedMapOf(
                "abs" to 1,
                "ceil" to 1,
                "floor" to 1,
                "round" to 1,
                "sqrt" to 1,
                "min" to 2,
                "max" to 2,
                "pow" to 2,
            )
        }
    }
}

data class LevelFormulaContext(
    val level: Int,
    val minimumLevel: Int,
    val maximumLevel: Int,
    val segmentMinimumLevel: Int,
)
