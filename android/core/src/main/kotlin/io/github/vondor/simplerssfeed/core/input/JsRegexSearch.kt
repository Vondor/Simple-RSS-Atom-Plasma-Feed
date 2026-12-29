// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.input

import io.github.vondor.simplerssfeed.core.isJsWord

/**
 * One search of a pattern in one text, which must be folded like the pattern.
 * It tries one way after the other like JavaScript, but keeps the ways left in
 * a list of its own instead of recursing, and ends after [maxSteps].
 */
internal class JsRegexSearch(
    private val program: JsRegexProgram,
    private val text: CharArray,
    private val maxSteps: Int,
) {
    /** The steps used so far. */
    var steps = 0
        private set

    private val registers = IntArray(program.registers) { -1 }

    /** Pairs of numbers: an address and a place in the text to go on, or -1 - register and its value before. */
    private var stack = IntArray(64)
    private var top = 0

    /** One bit for each choice at each place in the text: it was tried and led nowhere. */
    private var tried = LongArray(0)

    private object OutOfSteps : Exception() {
        private fun readResolve(): Any = OutOfSteps

        override fun fillInStackTrace(): Throwable = this
    }

    fun find(): Boolean =
        try {
            if (program.remembers) {
                // Each place further on costs a step, so later places are never reached.
                val places = text.size.coerceAtMost(maxSteps) + 1L
                val words = places * program.choices / 64 + 1
                count((words / 8).coerceAtMost(maxSteps.toLong()).toInt())
                tried = LongArray(words.toInt())
            }
            // A pattern that begins with "^" is found at the start or not at all.
            val lastStart = if (program.code[0] == JsRegexProgram.START) 0 else text.size
            (0..lastStart).any { run(0, it) }
        } catch (_: OutOfSteps) {
            false
        }

    private fun count(more: Int) {
        steps += more
        if (steps > maxSteps) throw OutOfSteps
    }

    private fun push(
        first: Int,
        second: Int,
    ) {
        if (top == stack.size) stack = stack.copyOf(2 * top)
        stack[top] = first
        stack[top + 1] = second
        top += 2
    }

    private fun set(
        register: Int,
        value: Int,
    ) {
        push(-1 - register, registers[register])
        registers[register] = value
    }

    /** Whether the instructions from [startPc] reach FOUND for the text from [startAt]. */
    private fun run(
        startPc: Int,
        startAt: Int,
    ): Boolean {
        val code = program.code
        val base = top
        var pc = startPc
        var at = startAt
        while (true) {
            count(1)
            val x = code[pc + 1]
            var next = pc + JsRegexProgram.WIDTH
            val matches =
                when (code[pc]) {
                    JsRegexProgram.FOUND -> {
                        return true
                    }

                    JsRegexProgram.ONE -> {
                        at < text.size && text[at++].code == x
                    }

                    JsRegexProgram.ONE_OF -> {
                        at < text.size && program.sets[x][text[at++].code]
                    }

                    JsRegexProgram.CHOICE -> {
                        if (code[next] == JsRegexProgram.ONE && (at == text.size || text[at].code != code[next + 1])) {
                            next = x
                            true
                        } else if (isNew(code[pc + 2], at)) {
                            push(x, at)
                            true
                        } else {
                            false
                        }
                    }

                    JsRegexProgram.JUMP -> {
                        next = x
                        true
                    }

                    JsRegexProgram.START -> {
                        at == 0
                    }

                    JsRegexProgram.END -> {
                        at == text.size
                    }

                    JsRegexProgram.WORD_EDGE -> {
                        isWordEdge(at)
                    }

                    JsRegexProgram.NO_WORD_EDGE -> {
                        !isWordEdge(at)
                    }

                    JsRegexProgram.KEEP -> {
                        set(x, at)
                        true
                    }

                    JsRegexProgram.SAME_AS -> {
                        val length = sameAs(x, at)
                        at += length
                        length >= 0
                    }

                    JsRegexProgram.AHEAD, JsRegexProgram.NOT_AHEAD -> {
                        next = x
                        lookAhead(pc, at)
                    }

                    JsRegexProgram.INIT -> {
                        set(x, 0)
                        set(x + 1, -1)
                        true
                    }

                    JsRegexProgram.LOOP -> {
                        val loop = program.loops[code[pc + 2]]
                        val rounds = registers[loop.register]
                        val times = loop.times
                        if (rounds > times.min && registers[loop.register + 1] == at) {
                            // A round more than needed that found nothing does not count.
                            false
                        } else {
                            if (rounds >= times.max) {
                                next = x
                            } else if (rounds >= times.min) {
                                push(if (times.greedy) x else next, at)
                                if (!times.greedy) next = x
                            }
                            true
                        }
                    }

                    else -> { // ENTER
                        set(x, registers[x] + 1)
                        set(x + 1, at)
                        val ends = program.loops[code[pc + 2]].groupEnds
                        count(ends.size)
                        for (end in ends) set(end, -1)
                        true
                    }
                }
            if (matches) {
                pc = next
                continue
            }
            // Go back to the last way left.
            while (true) {
                if (top == base) return false
                top -= 2
                val first = stack[top]
                if (first >= 0) {
                    pc = first
                    at = stack[top + 1]
                    break
                }
                registers[-1 - first] = stack[top + 1]
            }
        }
    }

    private fun isNew(
        choice: Int,
        at: Int,
    ): Boolean {
        if (!program.remembers) return true
        val bit = at.toLong() * program.choices + choice
        val word = (bit ushr 6).toInt()
        val mask = 1L shl (bit and 63).toInt()
        if (tried[word] and mask != 0L) return false
        tried[word] = tried[word] or mask
        return true
    }

    private fun lookAhead(
        pc: Int,
        at: Int,
    ): Boolean {
        val base = top
        val found = run(pc + JsRegexProgram.WIDTH, at)
        val negative = program.code[pc] == JsRegexProgram.NOT_AHEAD
        if (!found) return negative
        // Once found, a lookahead tries no other way. What its groups found
        // stays, and is put back when the search goes back behind it.
        var kept = base
        for (i in base until top step 2) {
            if (stack[i] >= 0) continue
            stack[kept] = stack[i]
            stack[kept + 1] = stack[i + 1]
            kept += 2
        }
        top = kept
        return !negative
    }

    /** The length of the group's text when the same follows at [at], otherwise -1. */
    private fun sameAs(
        register: Int,
        at: Int,
    ): Int {
        val from = registers[register]
        val end = registers[register + 1]
        // In JavaScript a group that did not take part matches nothing at all.
        if (end < 0) return 0
        val length = end - from
        if (length > text.size - at) return -1
        for (i in 0 until length) {
            if (text[from + i] != text[at + i]) return -1
            count(1)
        }
        return length
    }

    private fun isWordEdge(at: Int): Boolean =
        (at > 0 && isJsWord(text[at - 1])) != (at < text.size && isJsWord(text[at]))
}
