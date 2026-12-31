package io.github.thanhkaiba.kaimem.core

import io.github.thanhkaiba.kaimem.core.ai.PageLine
import io.github.thanhkaiba.kaimem.core.ai.PageReading
import io.github.thanhkaiba.kaimem.core.logic.ScanMerge
import io.github.thanhkaiba.kaimem.core.logic.Titles
import io.github.thanhkaiba.kaimem.core.model.TaskStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScanMergeTest {
    @Test
    fun `titles match across case, punctuation and a missed accent, but not across letters`() {
        assertTrue(Titles.same("Gọi anh Nam vụ hợp đồng", "goi anh nam vu hop dong"))
        assertTrue(Titles.same("Gọi anh Nam vụ hợp đồng", "GỌI ANH NAM, vụ hợp đông."))
        assertTrue(Titles.same("Mua quà sinh nhật mẹ", "Mua qua sinh nhật mẹ"))
        assertTrue(Titles.same("Mua ca", "Mua cá"))
        assertTrue(Titles.same("Đo huyết áp", "Do huyết áp"))
        // In Vietnamese the accent is part of the letter: these are different things to do.
        assertFalse(Titles.same("Mua cá", "Mua cà"))
        assertFalse(Titles.same("Gọi ba", "Gọi bà"))
        assertFalse(Titles.same("Nộp báo cáo thuế quý 4", "Nộp bảo cáo thuế quý 4"))
        assertEquals("dohuyetap4", Titles.normalize("Đo huyết áp 4!"))
        assertFalse(Titles.same("Gọi anh Nam", "Gọi anh Tâm"))
        assertFalse(Titles.same("Gọi anh Nam vụ hợp đồng", "Gọi anh Tâm vụ hợp đồng"))
        assertFalse(Titles.same("Mua sữa", "Mua sách"))
        assertFalse(Titles.same("", ""))
    }

    @Test
    fun `a first scan adds the unticked lines`() {
        val reading = PageReading(
            listOf(
                PageLine("Gọi anh Nam vụ hợp đồng", checked = false, dueDate = TODAY.plusDays(1), firstStep = "Mở danh bạ tìm số anh Nam"),
                PageLine("Mua quà sinh nhật mẹ", checked = false, uncertain = true),
                PageLine("Gửi mail cho chị Lan", checked = true),
            ),
        )
        val proposal = ScanMerge.propose(reading, tracked = emptyList())
        assertEquals(listOf("Gọi anh Nam vụ hợp đồng", "Mua quà sinh nhật mẹ"), proposal.newTasks.map { it.title })
        assertEquals(TODAY.plusDays(1), proposal.newTasks[0].dueDate)
        assertTrue(proposal.newTasks[1].uncertain)
        assertEquals(1, proposal.tickedUntracked)
        assertTrue(proposal.completed.isEmpty())
    }

    @Test
    fun `scanning the same page again in the evening adds nothing and completes ticked tasks`() {
        val call = task("1", "Gọi anh Nam vụ hợp đồng")
        val gift = task("2", "Mua quà sinh nhật mẹ")
        val reading = PageReading(
            listOf(
                // The reader recognised this one by id.
                PageLine("Gọi anh Nam vụ hợp đồng", checked = true, existingId = "1"),
                // This one it read slightly differently and did not recognise.
                PageLine("Mua qua sinh nhật mẹ", checked = false),
            ),
        )
        val proposal = ScanMerge.propose(reading, listOf(call, gift))
        assertTrue(proposal.newTasks.isEmpty())
        assertEquals(listOf("1"), proposal.completed.map { it.id })
        assertEquals(1, proposal.alreadyTracked)
    }

    @Test
    fun `a task done in the app but not ticked on paper does not come back`() {
        val done = task("1", "Gọi anh Nam vụ hợp đồng", status = TaskStatus.DONE, closedAt = 1)
        val reading = PageReading(listOf(PageLine("Gọi anh Nam vụ hợp đồng", checked = false)))
        val proposal = ScanMerge.propose(reading, listOf(done))
        assertTrue(proposal.newTasks.isEmpty())
        assertTrue(proposal.completed.isEmpty())
        // Not added on its own, but offered: the line may also be the same task written again.
        assertEquals(listOf("Gọi anh Nam vụ hợp đồng"), proposal.doneBefore.map { it.title })
        assertEquals(0, proposal.alreadyTracked)
    }

    @Test
    fun `an open task wins over a closed one with the same name`() {
        val lastWeek = task("1", "Uống thuốc", status = TaskStatus.DONE, closedAt = 1)
        val today = task("2", "Uống thuốc")
        // By title, and also when the reader named the closed one.
        for (id in listOf(null, "1")) {
            val reading = PageReading(listOf(PageLine("Uống thuốc", checked = true, existingId = id)))
            val proposal = ScanMerge.propose(reading, listOf(lastWeek, today))
            assertEquals(listOf("2"), proposal.completed.map { it.id })
            assertTrue(proposal.doneBefore.isEmpty())
        }
    }

    @Test
    fun `a ticked line for a task already closed needs nothing`() {
        val done = task("1", "Uống thuốc", status = TaskStatus.DONE, closedAt = 1)
        val reading = PageReading(listOf(PageLine("Uống thuốc", checked = true), PageLine("Uống thuốc", checked = false), PageLine("uống thuốc", checked = false)))
        val proposal = ScanMerge.propose(reading, listOf(done))
        assertEquals(2, proposal.alreadyTracked)
        assertEquals(1, proposal.doneBefore.size)
        assertTrue(proposal.newTasks.isEmpty())
    }

    @Test
    fun `an unknown id falls back to comparing titles, and repeated lines are added once`() {
        val call = task("1", "Gọi anh Nam vụ hợp đồng")
        val reading = PageReading(
            listOf(
                PageLine("Gọi anh Nam vụ hợp đồng", checked = true, existingId = "no-such-id"),
                PageLine("Đặt lịch khám răng", checked = false),
                PageLine("Đặt lịch khám răng.", checked = false),
                PageLine("   ", checked = false),
            ),
        )
        val proposal = ScanMerge.propose(reading, listOf(call))
        assertEquals(listOf("1"), proposal.completed.map { it.id })
        assertEquals(listOf("Đặt lịch khám răng"), proposal.newTasks.map { it.title })
    }

    @Test
    fun `tracked for reading keeps open tasks and recently closed ones`() {
        val day = 24L * 60 * 60 * 1000
        val now = 100 * day
        val tasks = listOf(
            task("open"),
            task("recent", status = TaskStatus.DONE, closedAt = now - 3 * day),
            task("old", status = TaskStatus.DONE, closedAt = now - 30 * day),
        )
        assertEquals(listOf("open", "recent"), ScanMerge.trackedForReading(tasks, now).map { it.id })
    }
}
