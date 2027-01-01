// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.input

import io.github.vondor.simplerssfeed.core.input.JsRegexNode.Choice
import io.github.vondor.simplerssfeed.core.input.JsRegexNode.Companion.UNLIMITED
import io.github.vondor.simplerssfeed.core.input.JsRegexNode.End
import io.github.vondor.simplerssfeed.core.input.JsRegexNode.Group
import io.github.vondor.simplerssfeed.core.input.JsRegexNode.LookAhead
import io.github.vondor.simplerssfeed.core.input.JsRegexNode.NoWordEdge
import io.github.vondor.simplerssfeed.core.input.JsRegexNode.One
import io.github.vondor.simplerssfeed.core.input.JsRegexNode.OneOf
import io.github.vondor.simplerssfeed.core.input.JsRegexNode.Reference
import io.github.vondor.simplerssfeed.core.input.JsRegexNode.Repeat
import io.github.vondor.simplerssfeed.core.input.JsRegexNode.Sequence
import io.github.vondor.simplerssfeed.core.input.JsRegexNode.Start
import io.github.vondor.simplerssfeed.core.input.JsRegexNode.Times
import io.github.vondor.simplerssfeed.core.input.JsRegexNode.WordEdge
import io.github.vondor.simplerssfeed.core.isAsciiDigit
import io.github.vondor.simplerssfeed.core.isAsciiLetter
import io.github.vondor.simplerssfeed.core.isJsSpace
import io.github.vondor.simplerssfeed.core.isJsWord
import java.util.BitSet

/** A pattern that JavaScript would refuse. */
internal class JsRegexSyntaxException(
    message: String,
) : Exception(message)

/** One part of a pattern that has been read. */
internal sealed interface JsRegexNode {
    /** One character, in the form JavaScript compares. */
    class One(
        val c: Char,
    ) : JsRegexNode

    class OneOf(
        val set: BitSet,
    ) : JsRegexNode

    class Sequence(
        val parts: List<JsRegexNode>,
    ) : JsRegexNode

    class Choice(
        val options: List<JsRegexNode>,
    ) : JsRegexNode

    /** [groups] are the numbers of the groups inside, which each repetition forgets. */
    class Repeat(
        val part: JsRegexNode,
        val times: Times,
        val groups: IntRange,
    ) : JsRegexNode

    class Group(
        val number: Int,
        val part: JsRegexNode,
    ) : JsRegexNode

    class LookAhead(
        val part: JsRegexNode,
        val negative: Boolean,
    ) : JsRegexNode

    /** The text group [number] found. */
    class Reference(
        val number: Int,
    ) : JsRegexNode

    data object Start : JsRegexNode

    data object End : JsRegexNode

    data object WordEdge : JsRegexNode

    data object NoWordEdge : JsRegexNode

    /** How often a part repeats; [max] is [UNLIMITED] without an upper end. */
    class Times(
        val min: Int,
        val max: Int,
        val greedy: Boolean,
    )

    companion object {
        const val UNLIMITED = Int.MAX_VALUE
    }
}

/** Reads one JavaScript pattern from start to end. */
internal class JsRegexParser(
    private val source: String,
) {
    private var at = 0
    private var opened = 0
    private val closed = BitSet()
    private val groupNames = HashMap<String, Int>()
    private val groupCount = countGroups()
    private var depth = 0

    /** The groups whose text a reference needs. */
    val referenced = BitSet()

    private fun fail(why: String): Nothing = throw JsRegexSyntaxException("$why at $at")

    private fun peek(): Char? = source.getOrNull(at)

    private fun skip(text: String): Boolean = source.startsWith(text, at).also { if (it) at += text.length }

    fun parse(): JsRegexNode {
        val pattern = alternatives()
        if (at < source.length) fail("Unmatched )")
        return pattern
    }

    private fun alternatives(): JsRegexNode {
        val options = ArrayList<JsRegexNode>()
        var parts = ArrayList<JsRegexNode>()
        while (true) {
            val c = peek()
            if (c != null && c != ')' && c != '|') {
                parts += term()
                continue
            }
            options += parts.singleOrNull() ?: Sequence(parts)
            if (c != '|') return options.singleOrNull() ?: Choice(options)
            at++
            parts = ArrayList()
        }
    }

    private fun term(): JsRegexNode {
        val c = source[at]
        if (quantifier() != null) fail("Nothing to repeat")
        at++
        val firstGroup = opened + 1
        val atom =
            when (c) {
                '^' -> {
                    return Start
                }

                '$' -> {
                    return End
                }

                '(' -> {
                    group()
                }

                '[' -> {
                    OneOf(readSet())
                }

                '.' -> {
                    ANY_IN_LINE
                }

                '\\' -> {
                    if (skip("b")) return WordEdge
                    if (skip("B")) return NoWordEdge
                    escape()
                }

                else -> {
                    literal(c)
                }
            }
        val times = quantifier() ?: return atom
        return Repeat(atom, times, firstGroup..opened)
    }

    /** Reads a quantifier; "{" that starts none is an ordinary character. */
    private fun quantifier(): Times? {
        val start = at
        val range =
            when {
                skip("*") -> 0L to UNLIMITED_COUNT
                skip("+") -> 1L to UNLIMITED_COUNT
                skip("?") -> 0L to 1L
                skip("{") -> countedRange()
                else -> null
            }
        if (range == null) {
            at = start
            return null
        }
        val max = if (range.second == UNLIMITED_COUNT) UNLIMITED else range.second.toInt()
        return Times(range.first.toInt(), max, greedy = !skip("?"))
    }

    private fun countedRange(): Pair<Long, Long>? {
        val min = number() ?: return null
        val max =
            when {
                !skip(",") -> min
                peek() == '}' -> UNLIMITED_COUNT
                else -> number() ?: return null
            }
        if (!skip("}")) return null
        if (min > max) fail("Numbers out of order")
        if (min > MAX_REPEAT || (max > MAX_REPEAT && max != UNLIMITED_COUNT)) fail("Too many repeats")
        return min to max
    }

    private fun number(): Long? {
        val start = at
        var value = 0L
        while (at < source.length && isAsciiDigit(source[at])) {
            value = (value * 10 + (source[at++] - '0')).coerceAtMost(UNLIMITED_COUNT)
        }
        return if (at == start) null else value
    }

    private fun group(): JsRegexNode {
        if (++depth > MAX_DEPTH) fail("Too many groups inside each other")
        var number = 0
        var ahead = false
        var negative = false
        when {
            skip("?:") -> {}

            skip("?=") -> {
                ahead = true
            }

            skip("?!") -> {
                ahead = true
                negative = true
            }

            skip("?<") -> {
                val name = groupName() ?: fail("Invalid group name")
                number = ++opened
                if (groupNames.put(name, number) != null) fail("Group name used twice")
            }

            peek() == '?' -> {
                fail("Unknown group")
            }

            else -> {
                number = ++opened
            }
        }
        val content = alternatives()
        if (!skip(")")) fail("Missing )")
        depth--
        if (ahead) return LookAhead(content, negative)
        if (number == 0) return content
        closed.set(number)
        return Group(number, content)
    }

    /** Reads `name>` after "(?<" or "\k<". */
    private fun groupName(): String? {
        val out = StringBuilder()
        while (at < source.length) {
            var c = source[at++]
            if (c == '>') return out.toString().ifEmpty { null }
            if (c == '\\') c = (if (skip("u")) hex(4) else null) ?: return null
            val allowed =
                c == '$' || c == '_' || Character.isUnicodeIdentifierStart(c) ||
                    (out.isNotEmpty() && (Character.isUnicodeIdentifierPart(c) || c == '\u200c' || c == '\u200d'))
            if (!allowed) return null
            out.append(c)
        }
        return null
    }

    /** An escape outside a set, after the backslash. */
    private fun escape(): JsRegexNode {
        val c = peek() ?: fail("Backslash at the end")
        if (c in '1'..'9') {
            val start = at
            val number = number()!!
            if (number <= groupCount) return reference(number.toInt())
            at = start
        }
        if (c == 'k') {
            val start = at++
            if (skip("<")) {
                val name = groupName()
                if (name != null) return reference(groupNames[name] ?: 0)
            }
            at = start
        }
        return builtInSet(c)?.let(::OneOf) ?: literal(escapedCharacter(inSet = false))
    }

    /** What a group found before; inside or in front of that group there is nothing yet. */
    private fun reference(number: Int): JsRegexNode {
        if (!closed[number]) return Sequence(emptyList())
        referenced.set(number)
        return Reference(number)
    }

    private fun builtInSet(c: Char): BitSet? {
        val set =
            when (c) {
                'd', 'D' -> DIGITS
                'w', 'W' -> WORD
                's', 'S' -> SPACE
                else -> return null
            }
        at++
        return if (c.isUpperCase()) complement(set) else set
    }

    /** The character an escape stands for; anything without a meaning stands for itself. */
    private fun escapedCharacter(inSet: Boolean): Char {
        val c = peek() ?: fail("Backslash at the end")
        if (c == 'c') {
            val control = source.getOrNull(at + 1)
            val valid = control != null && (isAsciiLetter(control) || (inSet && isJsWord(control)))
            // Otherwise the backslash itself is meant, and "c" follows as a character.
            if (!valid) return '\\'
            at += 2
            return (control.code and 31).toChar()
        }
        at++
        return when (c) {
            in '0'..'7' -> octal(c)
            'b' -> if (inSet) '\b' else c
            't' -> '\t'
            'n' -> '\n'
            'v' -> '\u000b'
            'f' -> '\u000c'
            'r' -> '\r'
            'x' -> hex(2) ?: c
            'u' -> hex(4) ?: c
            else -> c
        }
    }

    private fun octal(first: Char): Char {
        var value = first - '0'
        while (peek() in '0'..'7' && value * 8 + (source[at] - '0') <= 255) value = value * 8 + (source[at++] - '0')
        return value.toChar()
    }

    private operator fun CharRange.contains(c: Char?): Boolean = c != null && c >= first && c <= last

    private fun hex(length: Int): Char? {
        val digits = source.substring(at, (at + length).coerceAtMost(source.length))
        val isHex = digits.all { isAsciiDigit(it) || it in 'a'..'f' || it in 'A'..'F' }
        if (digits.length < length || !isHex) return null
        at += length
        return digits.toInt(16).toChar()
    }

    /** Reads a set after its "[". */
    private fun readSet(): BitSet {
        val negated = skip("^")
        val result = BitSet()
        while (!skip("]")) {
            val first = setMember()
            val isRange = peek() == '-' && at + 1 < source.length && source[at + 1] != ']'
            if (!isRange) {
                result.or(first.asSet())
                continue
            }
            at++
            val last = setMember()
            if (first is Member.One && last is Member.One) {
                if (first.c > last.c) fail("Range out of order")
                for (c in first.c..last.c) result.set(JsRegex.fold(c).code)
            } else {
                // "[\w-a]" is no range: the "-" is meant as a character.
                result.or(first.asSet())
                result.or(last.asSet())
                result.set('-'.code)
            }
        }
        return if (negated) complement(result) else result
    }

    private sealed interface Member {
        class One(
            val c: Char,
        ) : Member

        class Many(
            val set: BitSet,
        ) : Member

        fun asSet(): BitSet =
            when (this) {
                is One -> BitSet().apply { set(JsRegex.fold(c).code) }
                is Many -> set
            }
    }

    private fun setMember(): Member {
        val c = peek() ?: fail("Missing ]")
        at++
        if (c != '\\') return Member.One(c)
        val builtIn = peek()?.let(::builtInSet)
        return if (builtIn != null) Member.Many(builtIn) else Member.One(escapedCharacter(inSet = true))
    }

    /** How many groups the whole pattern has: a number up to that is a reference, otherwise a character. */
    private fun countGroups(): Int {
        var count = 0
        var inSet = false
        var i = 0
        while (i < source.length) {
            when (source[i]) {
                '\\' -> {
                    i++
                }

                '[' -> {
                    inSet = true
                }

                ']' -> {
                    inSet = false
                }

                '(' -> {
                    val named = source.startsWith("(?<", i)
                    if (!inSet && (named || source.getOrNull(i + 1) != '?')) count++
                }
            }
            i++
        }
        return count
    }

    companion object {
        private const val UNLIMITED_COUNT = 0xFFFFFFFFL

        /** More than this the original refuses. */
        private const val MAX_REPEAT = 16_777_216L

        /** Keeps reading a pattern within the stack of any thread. */
        private const val MAX_DEPTH = 200

        private val DIGITS = setOf(::isAsciiDigit)
        private val WORD = setOf(::isJsWord)
        private val SPACE = setOf(::isJsSpace)
        private val ANY_IN_LINE =
            OneOf(complement(setOf { it == '\n' || it == '\r' || it == '\u2028' || it == '\u2029' }))

        private fun setOf(contains: (Char) -> Boolean): BitSet {
            val result = BitSet()
            for (c in Char.MIN_VALUE..Char.MAX_VALUE) if (contains(c)) result.set(c.code)
            return result
        }

        private fun complement(set: BitSet): BitSet = (set.clone() as BitSet).apply { flip(0, Char.MAX_VALUE.code + 1) }

        private fun literal(c: Char): JsRegexNode = One(JsRegex.fold(c))
    }
}
