package io.github.thanhkaiba.kaimem.core

import io.github.thanhkaiba.kaimem.core.logic.DayPlan
import io.github.thanhkaiba.kaimem.core.model.DraftTask
import io.github.thanhkaiba.kaimem.core.model.TaskSource
import io.github.thanhkaiba.kaimem.core.model.TaskStatus
import io.github.thanhkaiba.kaimem.core.store.TaskRepo
import io.github.thanhkaiba.kaimem.core.store.TaskStore
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import java.time.Clock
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
}
