package com.stillpoint.app.core

import kotlin.random.Random

/** A maths question with one whole-number answer, which is always positive. */
data class Puzzle(val instruction: String, val question: String, val answer: Int)

/** Puzzles that take real effort, so switching grayscale off is never an impulse. */
object Puzzles {
    private val kinds: List<(Random) -> Puzzle> = listOf(::arithmetic, ::equation, ::sequence, ::remainder)

    /** A fresh puzzle of any kind. */
    fun next(random: Random = Random.Default): Puzzle = kinds.random(random)(random)

    fun isCorrect(puzzle: Puzzle, input: String): Boolean = input.trim().toIntOrNull() == puzzle.answer

    internal fun arithmetic(random: Random): Puzzle {
        val a = random.nextInt(23, 90)
        val b = random.nextInt(13, 20)
        val c = random.nextInt(101, 400)
        val d = random.nextInt(27, 100)
        return Puzzle("Work it out", "$a × $b + $c − $d", a * b + c - d)
    }

    internal fun equation(random: Random): Puzzle {
        val x = random.nextInt(12, 40)
        val right = random.nextInt(3, 7)
        val left = right + random.nextInt(3, 7)
        val minus = random.nextInt(5, 36)
        // At least 3 × 12 − 35 = 1, so the right-hand side is always written with a plus.
        val plus = (left - right) * x - minus
        return Puzzle("Find x", "${left}x − $minus = ${right}x + $plus", x)
    }

    internal fun sequence(random: Random): Puzzle {
        val times = random.nextInt(2, 4)
        val add = random.nextInt(3, 12)
        val terms = generateSequence(random.nextInt(2, 9)) { it * times + add }.take(6).toList()
        return Puzzle("What number comes next?", terms.dropLast(1).joinToString(", ") + ", ?", terms.last())
    }

    internal fun remainder(random: Random): Puzzle {
        val divisor = random.nextInt(13, 30)
        val answer = random.nextInt(1, divisor)
        val quotient = random.nextInt(101, 300)
        return Puzzle("What is the remainder?", "${divisor * quotient + answer} ÷ $divisor", answer)
    }
}
