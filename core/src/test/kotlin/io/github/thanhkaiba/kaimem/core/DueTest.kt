package io.github.thanhkaiba.kaimem.core

import io.github.thanhkaiba.kaimem.core.logic.Due
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DueTest {
    @Test
    fun `a time without a date is today while it is still ahead, otherwise tomorrow`() {
        assertEquals(TODAY, Due.dateFor(LocalTime.of(14, 0), at(10)))
        assertEquals(TODAY.plusDays(1), Due.dateFor(LocalTime.of(9, 0), at(10)))
        assertEquals(TODAY.plusDays(1), Due.dateFor(LocalTime.of(10, 0), at(10)))
        assertNull(Due.dateFor(null, at(10)))
    }
}
