package com.stillpoint.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PuzzleTest {
    private fun numbers(text: String) = Regex("\\d+").findAll(text).map { it.value.toInt() }.toList()

    private fun many(make: (Random) -> Puzzle) = List(2_000) { make(Random(it)) }

    @Test
    fun `every kind of puzzle comes up`() =
        assertEquals(4, many(Puzzles::next).map { it.instruction }.toSet().size)

    @Test
    fun `answers are positive and fit the answer field`() =
        many(Puzzles::next).forEach { assertTrue(it.toString(), it.answer in 1..999_999) }

    @Test
    fun `arithmetic answers match the question`() = many(Puzzles::arithmetic).forEach {
        val (a, b, c, d) = numbers(it.question)
        assertEquals(a * b + c - d, it.answer)
    }

    @Test
    fun `equations hold and never show a negative`() = many(Puzzles::equation).forEach {
        val (left, minus, right, plus) = numbers(it.question)
        assertTrue(it.question, plus > 0 && left > right)
        assertEquals(left * it.answer - minus, right * it.answer + plus)
    }

    @Test
    fun `sequences follow one rule all the way`() = many(Puzzles::sequence).forEach {
        val t = numbers(it.question) + it.answer
        val times = (t[2] - t[1]) / (t[1] - t[0])
        val add = t[1] - t[0] * times
        t.zipWithNext().forEach { (a, b) -> assertEquals(a * times + add, b) }
    }

    @Test
    fun `remainders match the question`() = many(Puzzles::remainder).forEach {
        val (n, divisor) = numbers(it.question)
        assertEquals(n % divisor, it.answer)
    }

    @Test
    fun `only the exact answer is accepted`() {
        val puzzle = Puzzle("", "", 42)
        assertTrue(Puzzles.isCorrect(puzzle, " 42 "))
        listOf("", "41", "420", "4 2", "-42", "abc", "99999999999999").forEach {
            assertFalse(it, Puzzles.isCorrect(puzzle, it))
        }
    }

    @Test
    fun `three right answers in a row finish a run, each a different kind`() {
        repeat(200) {
            var run = PuzzleRun(3)
            repeat(3) {
                assertFalse(run.isFinished)
                run = run.answer(run.current.answer.toString())
            }
            assertTrue(run.isFinished)
            assertEquals(3, run.solved.map { it.instruction }.toSet().size)
        }
    }

    @Test
    fun `a wrong answer goes back to the start`() {
        var run = PuzzleRun(3)
        repeat(2) { run = run.answer(run.current.answer.toString()) }
        run = run.answer("0")
        assertEquals(0, run.solved.size)
        assertFalse(run.isFinished)
    }
}
