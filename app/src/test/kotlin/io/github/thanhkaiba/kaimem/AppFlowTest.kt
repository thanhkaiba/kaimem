package io.github.thanhkaiba.kaimem

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import io.github.thanhkaiba.kaimem.core.model.DraftTask
import io.github.thanhkaiba.kaimem.core.model.TaskSource
import io.github.thanhkaiba.kaimem.data.Images
import io.github.thanhkaiba.kaimem.ui.ScanState
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalTime
import kotlin.concurrent.thread

/** Drives the real activity through the paths where the screens and the app's state meet. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class AppFlowTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val app get() = rule.activity.application as KaiMemApp
    private val vm get() = ViewModelProvider(rule.activity)[MainViewModel::class.java]

    private fun text(id: Int) = rule.activity.getString(id)
    private fun shows(id: Int) = rule.onAllNodesWithText(text(id)).fetchSemanticsNodes().isNotEmpty()

    /**
     * The library keeps one view-model factory for the whole process, holding the first
     * Application it was given. A real process has only one; here every test has its own, and
     * the next test's view model would otherwise be built on this test's data.
     */
    @After
    fun forgetApplication() {
        ViewModelProvider.AndroidViewModelFactory::class.java.getDeclaredField("_instance").apply {
            isAccessible = true
            set(null, null)
        }
    }

    private fun settle() {
        rule.waitForIdle()
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
    }

    @Test
    fun `a page photo is read, and a key problem leads to settings and back home`() {
        // A stored key that no longer decrypts, as after the app's data moved to another phone.
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putString("api_key", "zzz").commit()
        app.settings.setMorning(LocalTime.of(7, 30))
        rule.waitForIdle()

        rule.onNodeWithText(text(R.string.action_scan)).performClick()
        rule.waitForIdle()
        val camera = shadowOf(rule.activity).nextStartedActivityForResult
        val shot = Images.captureFile(rule.activity).apply { parentFile?.mkdirs() }
        shot.outputStream().use { Bitmap.createBitmap(1200, 1600, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, it) }
        rule.runOnUiThread { shadowOf(rule.activity).receiveResult(camera.intent, Activity.RESULT_OK, null) }

        // The photo opens, and the reading stops at the key, not at the photo.
        rule.waitUntil(10_000) { vm.scan.value is ScanState.Failed }
        val failed = vm.scan.value as ScanState.Failed
        assertTrue(failed.needsKey)
        assertEquals(text(R.string.ai_no_key), failed.message)
        assertFalse(app.settings.state.value.hasApiKey)

        settle()
        rule.onNodeWithText(text(R.string.notice_key_action)).performClick()
        settle()
        assertEquals(ScanState.Idle, vm.scan.value)
        assertTrue(shows(R.string.settings_key))
        assertFalse(shows(R.string.scan_title))

        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
        assertTrue(shows(R.string.action_scan))
        assertFalse(rule.activity.isFinishing)
    }

    @Test
    fun `the five minute screen counts as visible only while the app is in front`() {
        // Saved from another thread, as the app does it: the test itself runs on the main thread.
        val repo = app.repo
        thread { runBlocking { repo.add(DraftTask("Viết báo cáo"), TaskSource.QUICK) } }.join()
        rule.waitUntil(10_000) { vm.nowUi.value.pick != null }
        settle()
        rule.onNodeWithText(text(R.string.action_five_minutes)).performClick()
        settle()
        assertTrue(app.reminders.focusVisible)

        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        assertFalse(app.reminders.focusVisible)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertTrue(app.reminders.focusVisible)
    }
}
