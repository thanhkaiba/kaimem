package io.github.thanhkaiba.kaimem.core

import io.github.thanhkaiba.kaimem.core.ai.PageLine
import io.github.thanhkaiba.kaimem.core.ai.PageReading
import io.github.thanhkaiba.kaimem.core.logic.ScanMerge
import io.github.thanhkaiba.kaimem.core.logic.Suggestions
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SuggestionsTest {
    private val now = at(14)
    private val five = LocalTime.of(17, 0)

    @Test
    fun `a line with no date takes the proposed date and time`() {
        assertEquals(
            LocalDateTime.of(TODAY, five),
            Suggestions.usable(null, null, TODAY, five, now),
        )
    }

    @Test
    fun `a line that names a time gets no proposal`() {
        assertNull(Suggestions.usable(TODAY, LocalTime.of(9, 0), TODAY, five, now))
        assertNull(Suggestions.usable(null, LocalTime.of(9, 0), TODAY, five, now))
    }

    @Test
    fun `a line that names a date keeps it and only the time is proposed`() {
        val friday = TODAY.plusDays(1)
        assertEquals(
            LocalDateTime.of(friday, five),
            Suggestions.usable(friday, null, TODAY.plusDays(3), five, now),
        )
        // The reader may leave the date out when the line already has one.
        assertEquals(LocalDateTime.of(friday, five), Suggestions.usable(friday, null, null, five, now))
    }

    @Test
    fun `a proposal in the past or only minutes away is dropped`() {
        assertNull(Suggestions.usable(null, null, TODAY, LocalTime.of(9, 0), now))
        assertNull(Suggestions.usable(null, null, TODAY, LocalTime.of(14, 5), now))
        assertNull(Suggestions.usable(TODAY.minusDays(1), null, null, five, now))
        assertEquals(
            LocalDateTime.of(TODAY, LocalTime.of(14, 10)),
            Suggestions.usable(null, null, TODAY, LocalTime.of(14, 10), now),
        )
    }

    @Test
    fun `a proposal without a time, or weeks away, is dropped`() {
        assertNull(Suggestions.usable(null, null, TODAY, null, now))
        assertNull(Suggestions.usable(null, null, null, five, now))
        assertNull(Suggestions.usable(null, null, TODAY.plusDays(15), five, now))
        // A far date the person wrote themselves is theirs to keep.
        val far = TODAY.plusDays(40)
        assertEquals(LocalDateTime.of(far, five), Suggestions.usable(far, null, null, five, now))
    }

    @Test
    fun `a proposal travels with the new task to the confirmation screen`() {
        val at = LocalDateTime.of(TODAY, five)
        val proposal = ScanMerge.propose(
            PageReading(listOf(PageLine("Mua sữa", checked = false, suggestedAt = at), PageLine("Dọn bàn", checked = false))),
            tracked = emptyList(),
        )
        assertEquals(listOf(at, null), proposal.newTasks.map { it.suggestedAt })
        // Until it is accepted it is not the task's time.
        assertNull(proposal.newTasks[0].dueDate)
        assertNull(proposal.newTasks[0].dueTime)
    }
}
