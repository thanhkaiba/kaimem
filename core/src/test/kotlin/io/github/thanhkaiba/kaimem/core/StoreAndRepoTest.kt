package io.github.thanhkaiba.kaimem.core

import io.github.thanhkaiba.kaimem.core.logic.DayPlan
import io.github.thanhkaiba.kaimem.core.logic.Reminders
import io.github.thanhkaiba.kaimem.core.logic.Suggestions
import io.github.thanhkaiba.kaimem.core.model.DraftTask
import io.github.thanhkaiba.kaimem.core.model.TaskSource
import io.github.thanhkaiba.kaimem.core.model.TaskStatus
import io.github.thanhkaiba.kaimem.core.store.TaskRepo
import io.github.thanhkaiba.kaimem.core.store.TaskStore
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import java.time.Clock
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StoreAndRepoTest {
    private val dir: File = Files.createTempDirectory("kaimem").toFile()
    private val file = File(dir, "data.json")
    private var nextId = 0
    private fun repo(now: java.time.ZonedDateTime = at(10)) =
        TaskRepo(TaskStore.open(file), Clock.fixed(now.toInstant(), ZONE)) { "id${++nextId}" }

    @Test
    fun `data survives reopening the file`() = runTest {
        val repo = repo()
        repo.add(DraftTask("Gọi anh Nam", "Mở danh bạ", TODAY, LocalTime.of(17, 0)), TaskSource.PAGE, pageId = "p1")
        repo.addPage("p1", "p1.jpg")

        val reopened = TaskStore.open(file).data.value
        val task = reopened.tasks.single()
        assertEquals("Gọi anh Nam", task.title)
        assertEquals(TODAY, task.dueDate)
        assertEquals(LocalTime.of(17, 0), task.dueTime)
        assertEquals(TaskSource.PAGE, task.source)
        assertEquals("p1.jpg", reopened.pages.single().fileName)
    }

    @Test
    fun `a file that cannot be read is set aside, not overwritten`() = runTest {
        file.writeText("{ not json")
        val store = TaskStore.open(file)
        assertTrue(store.data.value.tasks.isEmpty())
        val kept = dir.listFiles()!!.single { it.name.startsWith("data.json.unreadable-") }
        assertEquals("{ not json", kept.readText())
    }

    @Test
    fun `a time is dropped when there is no date`() = runTest {
        val repo = repo()
        val task = repo.add(DraftTask("Tập thể dục", dueTime = LocalTime.of(6, 0)), TaskSource.QUICK)
        assertNull(task.dueTime)
    }

    @Test
    fun `done, reopen and drop`() = runTest {
        val repo = repo()
        val a = repo.add(DraftTask("A"), TaskSource.QUICK)
        repo.snooze(a.id, at(11), remind = true, countsAsPostpone = true)
        repo.markDone(a.id)
        val done = repo.task(a.id)!!
        assertEquals(TaskStatus.DONE, done.status)
        assertEquals(at(10).toInstant().toEpochMilli(), done.closedAt)
        assertNull(done.snoozedUntil)
        assertNull(done.remindAt)

        repo.reopen(a.id)
        assertEquals(TaskStatus.OPEN, repo.task(a.id)!!.status)
        repo.drop(a.id)
        assertEquals(TaskStatus.DROPPED, repo.task(a.id)!!.status)
        // Closing an already closed task changes nothing.
        repo.markDone(a.id)
        assertEquals(TaskStatus.DROPPED, repo.task(a.id)!!.status)
    }

    @Test
    fun `only real postponing is counted`() = runTest {
        val repo = repo()
        val a = repo.add(DraftTask("A"), TaskSource.QUICK)
        repo.snooze(a.id, at(11), remind = true, countsAsPostpone = true)
        repo.snooze(a.id, at(12), remind = false, countsAsPostpone = true)
        // Stopping after five minutes of work is not putting the task off.
        repo.snooze(a.id, at(19), remind = true, countsAsPostpone = false)
        val task = repo.task(a.id)!!
        assertEquals(2, task.postponeCount)
        assertEquals(at(19).toInstant().toEpochMilli(), task.snoozedUntil)
        assertNotNull(task.remindAt)

        repo.rewrite(a.id, "A nhỏ hơn", "Mở tệp")
        assertEquals(0, repo.task(a.id)!!.postponeCount)
        assertEquals("Mở tệp", repo.task(a.id)!!.firstStep)
    }

    @Test
    fun `planning the day replaces the earlier pick`() = runTest {
        val repo = repo()
        val a = repo.add(DraftTask("A"), TaskSource.QUICK)
        val b = repo.add(DraftTask("B"), TaskSource.QUICK)
        val c = repo.add(DraftTask("C"), TaskSource.QUICK)
        repo.planDay(TODAY, listOf(a.id, b.id))
        repo.planDay(TODAY, listOf(b.id, c.id))
        assertEquals(listOf(null, TODAY, TODAY), listOf(a, b, c).map { repo.task(it.id)!!.plannedFor })
    }

    @Test
    fun `the morning suggestion offers three, picked ones first`() = runTest {
        val repo = repo()
        val ids = listOf("A", "B", "C", "D").map { repo.add(DraftTask(it), TaskSource.QUICK).id }
        repo.snooze(ids[0], at(23), remind = false, countsAsPostpone = false)
        repo.planDay(TODAY, listOf(ids[3]))
        val suggestion = DayPlan.suggest(repo.data.value.tasks, at(10))
        // D was picked; A is suggested although snoozed, because planning is when to reconsider.
        assertEquals(listOf("D", "A", "B"), suggestion.map { it.title })
    }

    @Test
    fun `moving to tomorrow keeps a deadline a deadline and a time a time`() = runTest {
        val repo = repo()
        val dated = repo.add(DraftTask("Nộp báo cáo", dueDate = TODAY), TaskSource.PAGE)
        val timed = repo.add(DraftTask("Gọi anh Nam", dueDate = TODAY, dueTime = LocalTime.of(17, 0)), TaskSource.PAGE)
        val free = repo.add(DraftTask("Dọn bàn"), TaskSource.PAGE)
        listOf(dated, timed, free).forEach { repo.moveToTomorrow(it.id) }
        val tomorrow = TODAY.plusDays(1)
        assertEquals(tomorrow, repo.task(dated.id)!!.dueDate)
        assertEquals(tomorrow, repo.task(timed.id)!!.dueDate)
        assertEquals(LocalTime.of(17, 0), repo.task(timed.id)!!.dueTime)
        assertNull(repo.task(free.id)!!.dueDate)
        assertEquals(tomorrow, repo.task(free.id)!!.plannedFor)
    }

    @Test
    fun `a parsed note replaces the raw task unless the person changed it meanwhile`() = runTest {
        val repo = repo()
        val raw = repo.add(DraftTask("mai nhắc gọi anh nam vụ hợp đồng và mua sữa"), TaskSource.QUICK)
        repo.applyNoteParse(
            raw.id,
            raw.title,
            listOf(
                DraftTask("Gọi anh Nam vụ hợp đồng", "Mở danh bạ tìm số anh Nam", TODAY.plusDays(1)),
                DraftTask("Mua sữa", "Ghi sữa vào danh sách đi chợ"),
            ),
        )
        val tasks = repo.data.value.tasks
        assertEquals(listOf("Gọi anh Nam vụ hợp đồng", "Mua sữa"), tasks.map { it.title })
        assertEquals(raw.id, tasks[0].id)
        assertEquals(TODAY.plusDays(1), tasks[0].dueDate)

        val second = repo.add(DraftTask("ghi vội"), TaskSource.QUICK)
        repo.edit(second.id, "Ghi vội, đã sửa tay", null, null, null)
        repo.applyNoteParse(second.id, "ghi vội", listOf(DraftTask("Bản của máy")))
        assertEquals("Ghi vội, đã sửa tay", repo.task(second.id)!!.title)
    }

    @Test
    fun `a proposed time waits on the task until it is accepted or declined`() = runTest {
        val repo = repo(at(10))
        val five = LocalDateTime.of(TODAY, LocalTime.of(17, 0))
        val raw = repo.add(DraftTask("mua sữa, gọi ngân hàng"), TaskSource.QUICK)
        val applied = repo.applyNoteParse(
            raw.id,
            raw.title,
            listOf(DraftTask("Mua sữa", suggestedAt = five), DraftTask("Gọi ngân hàng", suggestedAt = five.minusHours(2))),
        )
        assertEquals(listOf(five, five.minusHours(2)), applied.map { it.suggestedAt })
        val (milk, bank) = applied

        // Waiting, it is not the task's time and reminds about nothing.
        assertNull(repo.task(milk.id)!!.dueTime)
        assertNull(Reminders.next(listOf(repo.task(milk.id)!!), LocalTime.of(7, 30), LocalTime.of(21, 0), at(10))?.taskId)
        assertEquals(five, Suggestions.pending(repo.task(milk.id)!!, at(10)))

        repo.acceptSuggestion(milk.id)
        val accepted = repo.task(milk.id)!!
        assertEquals(five, accepted.dueAt)
        assertNull(accepted.suggestedAt)
        assertEquals(milk.id, Reminders.next(listOf(accepted), LocalTime.of(7, 30), LocalTime.of(21, 0), at(10))?.taskId)

        repo.dismissSuggestion(bank.id)
        assertNull(repo.task(bank.id)!!.suggestedAt)
        assertNull(repo.task(bank.id)!!.dueDate)
    }

    @Test
    fun `a proposed time gives way to what the person does with the task`() = runTest {
        val repo = repo(at(10))
        val five = LocalDateTime.of(TODAY, LocalTime.of(17, 0))
        val task = repo.add(DraftTask("Mua sữa", suggestedAt = five), TaskSource.QUICK)

        // It has passed: nothing is offered, and accepting it sets no time in the past.
        assertNull(Suggestions.pending(repo.task(task.id)!!, at(18)))
        // A date the person adds is kept; only the time of day is still proposed.
        repo.edit(task.id, "Mua sữa", null, TODAY.plusDays(2), null)
        assertEquals(LocalDateTime.of(TODAY.plusDays(2), LocalTime.of(17, 0)), Suggestions.pending(repo.task(task.id)!!, at(18)))
        // A time the person sets ends the offer.
        repo.edit(task.id, "Mua sữa", null, TODAY.plusDays(2), LocalTime.of(8, 0))
        assertNull(repo.task(task.id)!!.suggestedAt)

        val closed = repo.add(DraftTask("Dọn bàn", suggestedAt = five), TaskSource.QUICK)
        repo.markDone(closed.id)
        assertNull(Suggestions.pending(repo.task(closed.id)!!, at(10)))

        // Saved and read back from the file.
        val kept = repo.add(DraftTask("Tưới cây", suggestedAt = five), TaskSource.QUICK)
        assertEquals(five, repo().task(kept.id)!!.suggestedAt)
    }

    @Test
    fun `evening look back`() = runTest {
        val repo = repo(at(21))
        val done = repo.add(DraftTask("Xong", dueDate = TODAY), TaskSource.PAGE)
        val left = repo.add(DraftTask("Còn lại", dueDate = TODAY), TaskSource.PAGE)
        repo.add(DraftTask("Tuần sau", dueDate = TODAY.plusDays(7)), TaskSource.PAGE)
        repo.markDone(done.id)
        val tasks = repo.data.value.tasks
        assertEquals(listOf("Xong"), DayPlan.doneToday(tasks, at(21)).map { it.title })
        assertEquals(listOf(left.id), DayPlan.leftOver(tasks, at(21)).map { it.id })
    }

    @Test
    fun `putting a dated task off to another day moves its date and keeps its time`() = runTest {
        val repo = repo(at(16, 40))
        val call = repo.add(DraftTask("Gọi anh Nam", dueDate = TODAY, dueTime = LocalTime.of(17, 0)), TaskSource.QUICK)
        val later = repo.add(DraftTask("Nộp hồ sơ", dueDate = TODAY.plusDays(5)), TaskSource.QUICK)
        val tomorrowMorning = at(7, 30, TODAY.plusDays(1))

        repo.snooze(call.id, at(17, 40), remind = true, countsAsPostpone = true)
        assertEquals(TODAY, repo.task(call.id)?.dueDate)

        repo.snooze(call.id, tomorrowMorning, remind = false, countsAsPostpone = true)
        repo.snooze(later.id, tomorrowMorning, remind = false, countsAsPostpone = true)
        assertEquals(LocalDateTime.of(TODAY.plusDays(1), LocalTime.of(17, 0)), repo.task(call.id)?.dueAt)
        assertEquals(TODAY.plusDays(5), repo.task(later.id)?.dueDate)
    }
}
