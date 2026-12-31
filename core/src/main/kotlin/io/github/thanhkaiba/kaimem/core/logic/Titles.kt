package io.github.thanhkaiba.kaimem.core.logic

import java.text.Normalizer

/**
 * Compares task titles loosely, so the same handwritten line read twice (with a missing accent,
 * different capitals or punctuation) is recognised as one task and not added again.
 *
 * Letters must match exactly. Treating "Gọi anh Nam" and "Gọi anh Tâm" as one task would quietly
 * lose a task, which is worse than showing a duplicate the person can untick.
 */
object Titles {
    private val marks = Regex("\\p{M}+")
    private val notWord = Regex("[^\\p{L}\\p{Nd}]+")

    /** Lower case, no accents, no punctuation or spaces. */
    fun normalize(title: String): String =
        Normalizer.normalize(title.lowercase(), Normalizer.Form.NFD)
            .replace(marks, "")
            .replace('đ', 'd')
            .replace(notWord, "")

    fun same(a: String, b: String): Boolean {
        val x = normalize(a)
        return x.isNotEmpty() && x == normalize(b)
    }
}
