package io.github.thanhkaiba.kaimem

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.thanhkaiba.kaimem.core.logic.NowPick
import io.github.thanhkaiba.kaimem.core.logic.NowReason
import io.github.thanhkaiba.kaimem.core.model.DraftTask
import io.github.thanhkaiba.kaimem.core.model.Task
import io.github.thanhkaiba.kaimem.core.model.TaskStatus
import io.github.thanhkaiba.kaimem.data.Credential
import io.github.thanhkaiba.kaimem.data.InstallState
import io.github.thanhkaiba.kaimem.data.SettingsState
import io.github.thanhkaiba.kaimem.ui.CompletedRow
import io.github.thanhkaiba.kaimem.ui.DayStep
import io.github.thanhkaiba.kaimem.ui.DraftRow
import io.github.thanhkaiba.kaimem.ui.EveningScreen
import io.github.thanhkaiba.kaimem.ui.FocusScreen
import io.github.thanhkaiba.kaimem.ui.MorningScreen
import io.github.thanhkaiba.kaimem.ui.NowScreen
import io.github.thanhkaiba.kaimem.ui.NowUi
import io.github.thanhkaiba.kaimem.ui.ScanScreen
import io.github.thanhkaiba.kaimem.ui.ScanState
import io.github.thanhkaiba.kaimem.ui.SettingsScreen
import io.github.thanhkaiba.kaimem.ui.Sheet
import io.github.thanhkaiba.kaimem.ui.SheetActions
import io.github.thanhkaiba.kaimem.ui.SheetHost
import io.github.thanhkaiba.kaimem.ui.TasksScreen
import io.github.thanhkaiba.kaimem.ui.theme.KaiMemTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Renders each screen with sample data and saves it as an image under app/build/screens,
 * so the layout can be looked at without a phone. It checks that the screens draw without
 * crashing; the images themselves are for a person to judge.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi", application = android.app.Application::class)
class ScreenshotTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val zone = ZoneId.of("Asia/Ho_Chi_Minh")
    private val now = ZonedDateTime.of(2026, 12, 31, 9, 10, 0, 0, zone)
    private val today: LocalDate = now.toLocalDate()
    private val millis = now.toInstant().toEpochMilli()

    private fun task(
        id: String,
        title: String,
        firstStep: String? = null,
        dueDate: LocalDate? = null,
        dueTime: LocalTime? = null,
        status: TaskStatus = TaskStatus.OPEN,
        plannedFor: LocalDate? = null,
        postponeCount: Int = 0,
    ) = Task(
        id = id, title = title, firstStep = firstStep, dueDate = dueDate, dueTime = dueTime, status = status,
        createdAt = millis - 3_600_000, closedAt = if (status == TaskStatus.DONE) millis - 600_000 else null,
        plannedFor = plannedFor, postponeCount = postponeCount,
    )

    private val contract = task("1", "Gửi hợp đồng cho chị Lan", "Mở file hợp đồng và đọc lại trang đầu", today, plannedFor = today)
    private val call = task("2", "Gọi anh Nam vụ bảo hành", "Tìm số anh Nam trong danh bạ", today, LocalTime.of(14, 0))
    private val tax = task("3", "Nộp tờ khai thuế quý 4", "Đăng nhập trang thuế điện tử", today.plusDays(5))
    private val gym = task("4", "Đăng ký lại thẻ tập", null)
    private val report = task("5", "Viết báo cáo tuần", "Mở file báo cáo tuần trước", today, status = TaskStatus.DONE)
    private val bill = task("6", "Đóng tiền điện", null, today, status = TaskStatus.DONE)
    private val all = listOf(contract, call, tax, gym, report, bill)

    private val actions = SheetActions(
        dismiss = {}, quickAdd = {}, snooze = { _, _, _ -> }, stuckReason = { _, _ -> }, notNow = {},
        acceptProposal = {}, keepAsIs = {}, saveEdit = { _, _, _, _, _ -> }, drop = {},
    )

    private fun shoot(name: String, content: @Composable () -> Unit) {
        rule.setContent { KaiMemTheme { content() } }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/screens/$name.png")
    }

    /** For bottom sheets, which live in a window of their own. */
    private fun shootWithSheet(name: String, sheet: Sheet) {
        rule.setContent {
            KaiMemTheme {
                Home(nowUi())
                SheetHost(sheet, now, LocalTime.of(7, 30), aiReady = true, actions = actions)
            }
        }
        rule.waitForIdle()
        captureScreenRoboImage("build/screens/$name.png")
    }

    private fun nowUi(pick: Task? = contract, hasKey: Boolean = true, open: Int = 4) = NowUi(
        now = now,
        pick = pick?.let { NowPick(it, NowReason.PLANNED_TODAY) },
        others = if (pick == null) 0 else 2,
        nextTimed = if (pick == null) null else call,
        openCount = open,
        aiReady = hasKey,
        notificationsOn = hasKey,
    )

    @Composable
    private fun Home(ui: NowUi) = NowScreen(
        ui = ui, snackbar = SnackbarHostState(), onStartFive = {}, onDone = {}, onLater = {}, onDrop = {}, onEdit = {},
        onAcceptSuggestion = {}, onDismissSuggestion = {}, onScan = {}, onQuick = {}, onOpenTasks = {}, onOpenDayStep = {}, onOpenSettings = {}, onEnableNotifications = {},
    )

    @Test
    fun now() = shoot("01-now") { Home(nowUi()) }

    @Test
    @Config(qualifiers = "+night")
    fun nowDark() = shoot("02-now-dark") { Home(nowUi()) }

    @Test
    fun nowWithSuggestion() = shoot("17-now-suggestion") {
        val bank = task("8", "Gọi ngân hàng hỏi về thẻ", "Tìm số tổng đài ở mặt sau thẻ").copy(suggestedAt = today.atTime(15, 0))
        Home(nowUi(pick = bank).copy(pick = NowPick(bank, NowReason.ANYTIME), others = 0, nextTimed = null))
    }

    @Test
    fun sheetEditWithSuggestion() = shootWithSheet(
        "18-sheet-edit-suggestion",
        Sheet.Edit(task("8", "Gọi ngân hàng hỏi về thẻ", "Tìm số tổng đài ở mặt sau thẻ").copy(suggestedAt = today.atTime(15, 0))),
    )

    @Test
    fun firstRun() = shoot("03-first-run") { Home(nowUi(pick = null, hasKey = false, open = 0)) }

    @Test
    fun nothingNow() = shoot("04-nothing-now") {
        Home(nowUi(pick = null, open = 3).copy(nextTimed = call, dayStep = DayStep.EVENING))
    }

    @Test
    fun scanReview() {
        val state = ScanState.Review(
            pageId = "p",
            image = pagePhoto(),
            drafts = listOf(
                DraftRow(0, DraftTask("Gửi hợp đồng cho chị Lan", "Mở file hợp đồng", today, suggestedAt = today.atTime(10, 30))),
                DraftRow(1, DraftTask("Gọi anh Nam vụ bảo hành", null, today, LocalTime.of(14, 0))),
                DraftRow(2, DraftTask("Mua quà sinh nhật mẹ", null, uncertain = true, suggestedAt = today.atTime(17, 30))),
                DraftRow(3, DraftTask("Uống thuốc"), included = false, doneBefore = true),
            ),
            completed = listOf(CompletedRow(report)),
            alreadyTracked = 2,
            tickedUntracked = 0,
            note = null,
        )
        shoot("05-scan-review") {
            ScanScreen(state, today, {}, {}, {}, {}, {}, { _, _ -> }, {}, {})
        }
    }

    @Test
    fun scanFailed() = shoot("06-scan-failed") {
        ScanScreen(
            ScanState.Failed(pagePhoto(), "Không kết nối được. Kiểm tra mạng rồi thử lại.", needsKey = false, canRetry = true),
            today, {}, {}, {}, {}, {}, { _, _ -> }, {}, {},
        )
    }

    @Test
    fun tasks() = shoot("07-tasks") { TasksScreen(all, now, SnackbarHostState(), {}, { _, _ -> }, {}, {}, {}) }

    @Test
    fun morning() = shoot("08-morning") {
        MorningScreen(listOf(contract, tax, gym, task("7", "Dọn bàn làm việc")), listOf(call), today, {}, {})
    }

    @Test
    fun evening() = shoot("09-evening") {
        EveningScreen(listOf(report, bill), listOf(contract, gym), SnackbarHostState(), {}, {}, {}, {}, {})
    }

    @Test
    fun focus() = shoot("10-focus") {
        FocusScreen(contract, endsAt = 1_000_000L + 3 * 60_000 + 20_000, totalMillis = 300_000, clock = { 1_000_000L }, {}, {}, {})
    }

    @Test
    fun settings() = shoot("11-settings") {
        SettingsScreen(settingsState(Credential.NONE), InstallState.Missing, true, "1.0", {}, {}, {}, {}, {}, {}, {})
    }

    @Test
    fun settingsClaudeCode() = shoot("11b-settings-claude-code") {
        SettingsScreen(settingsState(Credential.CLAUDE_CODE), InstallState.Missing, true, "1.0", {}, {}, {}, {}, {}, {}, {})
    }

    @Test
    fun settingsDownloading() = shoot("11c-settings-downloading") {
        SettingsScreen(settingsState(Credential.CLAUDE_CODE), InstallState.Downloading(0.42f), true, "1.0", {}, {}, {}, {}, {}, {}, {})
    }

    private fun settingsState(credential: Credential) =
        SettingsState(credential, claudeCodeReady = false, LocalTime.of(7, 30), LocalTime.of(21, 0), null)

    @Test
    fun sheetSnooze() = shootWithSheet("12-sheet-snooze", Sheet.Snooze(contract, countsAsPostpone = true))

    @Test
    fun sheetStuck() = shootWithSheet("13-sheet-stuck", Sheet.StuckAsk(contract))

    @Test
    fun sheetProposal() = shootWithSheet(
        "14-sheet-proposal",
        Sheet.StuckProposal(contract, "Gửi hợp đồng cho chị Lan", "Mở email, gõ tên chị Lan vào ô người nhận", fromAi = true),
    )

    @Test
    fun sheetQuickAdd() = shootWithSheet("15-sheet-quick", Sheet.QuickAdd)

    @Test
    fun sheetEdit() = shootWithSheet("16-sheet-edit", Sheet.Edit(call))

    /** A stand-in for a photographed notebook page. */
    private fun pagePhoto(): File {
        val bitmap = Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(250, 247, 238))
        val rule = Paint().apply { color = Color.rgb(196, 208, 222); strokeWidth = 2f }
        val ink = Paint().apply { color = Color.rgb(40, 50, 90); strokeWidth = 5f; style = Paint.Style.STROKE; isAntiAlias = true }
        val text = Paint().apply { color = Color.rgb(40, 50, 90); textSize = 44f; isAntiAlias = true; textSkewX = -0.2f }
        val lines = listOf("Gui hop dong cho chi Lan", "Goi anh Nam 14h", "Mua qua sinh nhat me", "Viet bao cao tuan")
        for (i in 0 until 14) canvas.drawLine(0f, 150f + i * 80f, 900f, 150f + i * 80f, rule)
        lines.forEachIndexed { i, line ->
            val y = 150f + (i + 1) * 80f
            canvas.drawRect(70f, y - 50f, 110f, y - 10f, ink)
            canvas.drawText(line, 140f, y - 12f, text)
        }
        val file = File.createTempFile("page", ".jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return file
    }
}
