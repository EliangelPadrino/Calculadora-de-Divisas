package com.example

import com.example.ui.ScientificExpressionEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.E
import kotlin.math.PI

class ScientificExpressionEvaluatorTest {

    @Test
    fun `trigonometry in degree mode`() {
        assertEquals(0.5, ScientificExpressionEvaluator.evaluate(listOf("sin", "(", 30.0, ")"), isDegreeMode = true), 1e-9)
        assertEquals(1.0, ScientificExpressionEvaluator.evaluate(listOf("sin", "(", 90.0, ")"), isDegreeMode = true), 1e-9)
        assertEquals(0.0, ScientificExpressionEvaluator.evaluate(listOf("sin", "(", 180.0, ")"), isDegreeMode = true), 1e-9)
        assertEquals(0.5, ScientificExpressionEvaluator.evaluate(listOf("cos", "(", 60.0, ")"), isDegreeMode = true), 1e-9)
        assertEquals(1.0, ScientificExpressionEvaluator.evaluate(listOf("tan", "(", 45.0, ")"), isDegreeMode = true), 1e-9)
        assertTrue(ScientificExpressionEvaluator.evaluate(listOf("tan", "(", 90.0, ")"), isDegreeMode = true).isNaN())
    }

    @Test
    fun `trigonometry in radian mode`() {
        assertEquals(1.0, ScientificExpressionEvaluator.evaluate(listOf("sin", "(", "π", "÷", 2.0, ")"), isDegreeMode = false), 1e-9)
        assertEquals(-1.0, ScientificExpressionEvaluator.evaluate(listOf("cos", "(", "π", ")"), isDegreeMode = false), 1e-9)
        assertEquals(0.0, ScientificExpressionEvaluator.evaluate(listOf("tan", "(", "π", ")"), isDegreeMode = false), 1e-9)
    }

    @Test
    fun `logarithms and square root`() {
        assertEquals(2.0, ScientificExpressionEvaluator.evaluate(listOf("log", "(", 100.0, ")")), 1e-9)
        assertEquals(1.0, ScientificExpressionEvaluator.evaluate(listOf("ln", "(", "e", ")")), 1e-9)
        assertEquals(4.0, ScientificExpressionEvaluator.evaluate(listOf("√", "(", 16.0, ")")), 1e-9)
        assertTrue(ScientificExpressionEvaluator.evaluate(listOf("√", "(", "-", 4.0, ")")).isNaN())
        assertTrue(ScientificExpressionEvaluator.evaluate(listOf("ln", "(", 0.0, ")")).isNaN())
        assertTrue(ScientificExpressionEvaluator.evaluate(listOf("log", "(", "-", 10.0, ")")).isNaN())
    }

    @Test
    fun `powers and right associativity`() {
        assertEquals(8.0, ScientificExpressionEvaluator.evaluate(listOf(2.0, "^", 3.0)), 1e-9)
        // 2 ^ 3 ^ 2 = 2 ^ 9 = 512
        assertEquals(512.0, ScientificExpressionEvaluator.evaluate(listOf(2.0, "^", 3.0, "^", 2.0)), 1e-9)
        // -2 ^ 2 = -(2^2) = -4
        assertEquals(-4.0, ScientificExpressionEvaluator.evaluate(listOf("-", 2.0, "^", 2.0)), 1e-9)
        // (-2) ^ 2 = 4
        assertEquals(4.0, ScientificExpressionEvaluator.evaluate(listOf("(", "-", 2.0, ")", "^", 2.0)), 1e-9)
    }

    @Test
    fun `constants and implicit multiplication`() {
        assertEquals(2.0 * PI, ScientificExpressionEvaluator.evaluate(listOf(2.0, "π")), 1e-9)
        assertEquals(PI * E, ScientificExpressionEvaluator.evaluate(listOf("π", "e")), 1e-9)
        // 2 sin(30) = 1.0
        assertEquals(1.0, ScientificExpressionEvaluator.evaluate(listOf(2.0, "sin", "(", 30.0, ")"), isDegreeMode = true), 1e-9)
        // 3 √(9) = 9.0
        assertEquals(9.0, ScientificExpressionEvaluator.evaluate(listOf(3.0, "√", "(", 9.0, ")")), 1e-9)
    }

    @Test
    fun `division by zero returns NaN`() {
        assertTrue(ScientificExpressionEvaluator.evaluate(listOf(10.0, "÷", 0.0)).isNaN())
    }
}
