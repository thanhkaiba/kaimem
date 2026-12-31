package io.github.thanhkaiba.kaimem.core.logic

import java.text.Normalizer

/**
 * Compares task titles loosely, so the same handwritten line read twice (different capitals or
 * punctuation, an accent missed) is recognised as one task and not added again.
 *
 * Letters must match exactly, and in Vietnamese the accents are part of the letter: "Mua cá" and
 * "Mua cà" are different tasks. An accent that is missing on one side is forgiven when the rest
 * of the title pins the task down (three words or more), or when that side has no accents at
 * all, which is how many people write by hand. Two different accents never match. Treating two
 * tasks as one would quietly lose a task, which is worse than showing a duplicate the person can
 * untick.
 */
object Titles {
    private val notWord = Regex("[^\\p{L}\\p{Nd}\\p{M}]+")

    /** Stands for the bar of "đ", so that it is handled like any other accent. */
    private const val STROKE = '\u0335'

    private fun isMark(c: Char): Boolean = when (Character.getType(c)) {
        Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(), Character.ENCLOSING_MARK.toInt() -> true
        else -> false
    }

    /** Lower-case words with accents split off their letters. */
    private fun words(title: String): List<String> =
        Normalizer.normalize(title.lowercase(), Normalizer.Form.NFD)
            .replace("đ", "d$STROKE")
            .split(notWord)
            .filter { it.isNotEmpty() }

    /** Each letter with its accents: "quà" gives "q", "u", "a" + grave. */
    private fun letters(words: List<String>): List<String> {
        val out = mutableListOf<String>()
        for (c in words.joinToString("")) {
            if (isMark(c) && out.isNotEmpty()) out[out.lastIndex] = out.last() + c else out += c.toString()
        }
        return out
    }

    /** Lower case, no accents, no punctuation or spaces. */
    fun normalize(title: String): String = words(title).joinToString("").filterNot(::isMark)

    fun same(a: String, b: String): Boolean {
        val wordsA = words(a)
        val wordsB = words(b)
        val x = letters(wordsA)
        val y = letters(wordsB)
        if (x.isEmpty() || x.size != y.size) return false
        var accentMissing = false
        for (i in x.indices) {
            if (x[i] == y[i]) continue
            if (x[i][0] != y[i][0]) return false
            val marksX = x[i].drop(1).toSet()
            val marksY = y[i].drop(1).toSet()
            // One has an accent the other lacks is a slip; each having its own is another word.
            if (!marksX.containsAll(marksY) && !marksY.containsAll(marksX)) return false
            accentMissing = true
        }
        if (!accentMissing) return true
        val unaccented = x.all { it.length == 1 } || y.all { it.length == 1 }
        return unaccented || minOf(wordsA.size, wordsB.size) >= 3
    }
}
