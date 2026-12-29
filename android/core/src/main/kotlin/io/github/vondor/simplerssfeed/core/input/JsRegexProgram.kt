// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.input

import io.github.vondor.simplerssfeed.core.input.JsRegexNode.Companion.UNLIMITED
import java.util.BitSet

/**
 * A pattern as a list of instructions for [JsRegexSearch], each an operation
 * with two numbers. There are two kinds of program:
 *
 * - [remembers] is true: repetitions are written out and nothing but the place
 *   in the program and in the text decides what follows. The search remembers
 *   the places that led nowhere, so its work grows with the length of the text
 *   and not with the number of ways to divide it.
 * - Otherwise the program counts repetitions and keeps the text of groups. Only
 *   lookaheads, references and very long counted repetitions need this.
 */
internal class JsRegexProgram private constructor(
    private val referenced: BitSet,
    val remembers: Boolean,
) {
    var code = IntArray(48)
        private set
    private var size = 0
    val sets = ArrayList<BitSet>()

    /** How many instructions choose between two ways; each has its own number. */
    var choices = 0
        private set

    /** How many numbers a search keeps: two for each group, then two for each loop. */
    var registers = 2 * referenced.length()
        private set

    private class TooLong : Exception()

    private fun add(
        op: Int,
        x: Int = 0,
        y: Int = 0,
    ): Int {
        if (remembers && size >= MAX_WRITTEN_OUT * WIDTH) throw TooLong()
        if (size == code.size) code = code.copyOf(2 * size)
        code[size] = op
        code[size + 1] = x
        code[size + 2] = y
        size += WIDTH
        return size - WIDTH
    }

    private fun build(node: JsRegexNode) {
        when (node) {
            is JsRegexNode.One -> {
                add(ONE, node.c.code)
            }

            is JsRegexNode.OneOf -> {
                val known = sets.indexOfFirst { it === node.set }
                add(ONE_OF, if (known >= 0) known else sets.size)
                if (known < 0) sets += node.set
            }

            is JsRegexNode.Sequence -> {
                node.parts.forEach(::build)
            }

            is JsRegexNode.Choice -> {
                buildChoice(node.options)
            }

            is JsRegexNode.Repeat -> {
                if (remembers) writeOut(node.part, node.times) else buildLoop(node)
            }

            is JsRegexNode.Group -> {
                val keep = !remembers && referenced[node.number]
                if (keep) add(KEEP, 2 * node.number - 2)
                build(node.part)
                if (keep) add(KEEP, 2 * node.number - 1)
            }

            is JsRegexNode.LookAhead -> {
                if (remembers) throw TooLong()
                val look = add(if (node.negative) NOT_AHEAD else AHEAD)
                build(node.part)
                add(FOUND)
                code[look + 1] = size
            }

            is JsRegexNode.Reference -> {
                if (remembers) throw TooLong()
                add(SAME_AS, 2 * node.number - 2)
            }

            JsRegexNode.Start -> {
                add(START)
            }

            JsRegexNode.End -> {
                add(END)
            }

            JsRegexNode.WordEdge -> {
                add(WORD_EDGE)
            }

            JsRegexNode.NoWordEdge -> {
                add(NO_WORD_EDGE)
            }
        }
    }

    /** Continues behind this instruction and, when that fails, at an address set later. */
    private fun addChoice(): Int = add(CHOICE, 0, choices++)

    private fun buildChoice(options: List<JsRegexNode>) {
        val toEnd = ArrayList<Int>()
        for (i in options.indices) {
            val isLast = i == options.lastIndex
            val choice = if (isLast) -1 else addChoice()
            build(options[i])
            if (isLast) break
            toEnd += add(JUMP)
            code[choice + 1] = size
        }
        toEnd.forEach { code[it + 1] = size }
    }

    /**
     * A repetition without counting: "a{2,3}" as "aa" and one more that may be
     * missing. As only the answer yes or no counts, greedy or not is the same.
     */
    private fun writeOut(
        part: JsRegexNode,
        times: JsRegexNode.Times,
    ) {
        val unlimited = times.max == UNLIMITED
        var last = size
        for (i in 0 until times.min) {
            last = size
            build(part)
            if (size == last) return // an empty part stays empty, however often
        }
        if (unlimited && times.min > 0) {
            val choice = addChoice()
            add(JUMP, last)
            code[choice + 1] = size
        } else if (unlimited) {
            val choice = addChoice()
            build(part)
            add(JUMP, choice)
            code[choice + 1] = size
        } else {
            val toEnd = ArrayList<Int>()
            for (i in times.min until times.max) {
                toEnd += addChoice()
                build(part)
            }
            toEnd.forEach { code[it + 1] = size }
        }
    }

    /** INIT, LOOP (enter the next round or leave), ENTER, the part, back to LOOP. */
    private fun buildLoop(node: JsRegexNode.Repeat) {
        val register = registers
        registers += 2
        add(INIT, register)
        val loop = add(LOOP, 0, loops.size)
        val enter = add(ENTER, register, loops.size)
        val groups = node.groups.filter { referenced[it] }.map { 2 * it - 1 }
        loops += Loop(register, node.times, groups.toIntArray())
        build(node.part)
        add(JUMP, loop)
        code[loop + 1] = size
        check(enter == loop + WIDTH)
    }

    val loops = ArrayList<Loop>()

    /** [groupEnds]: the registers to clear in each round, as each round forgets its groups. */
    class Loop(
        val register: Int,
        val times: JsRegexNode.Times,
        val groupEnds: IntArray,
    )

    companion object {
        const val WIDTH = 3

        const val FOUND = 0
        const val ONE = 1
        const val ONE_OF = 2
        const val CHOICE = 3
        const val JUMP = 4
        const val START = 5
        const val END = 6
        const val WORD_EDGE = 7
        const val NO_WORD_EDGE = 8
        const val KEEP = 9
        const val SAME_AS = 10
        const val AHEAD = 11
        const val NOT_AHEAD = 12
        const val INIT = 13
        const val LOOP = 14
        const val ENTER = 15

        /** A pattern that needs more instructions without counting is counted instead. */
        private const val MAX_WRITTEN_OUT = 4000

        fun compile(parser: JsRegexParser): JsRegexProgram {
            val pattern = parser.parse()
            return try {
                build(pattern, parser.referenced, remembers = true)
            } catch (_: TooLong) {
                build(pattern, parser.referenced, remembers = false)
            }
        }

        private fun build(
            pattern: JsRegexNode,
            referenced: BitSet,
            remembers: Boolean,
        ): JsRegexProgram =
            JsRegexProgram(referenced, remembers).apply {
                build(pattern)
                add(FOUND)
            }
    }
}
