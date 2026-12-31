package io.github.thanhkaiba.kaimem.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.GeneralSecurityException
import java.time.LocalTime

/** A five-minute start on one task. */
data class FocusSession(val taskId: String, val endsAt: Long)

data class SettingsState(
    val hasApiKey: Boolean,
    /** When the day's few tasks are suggested. */
    val morning: LocalTime,
    /** When the reminder to photograph today's page arrives. */
    val evening: LocalTime,
    val focus: FocusSession?,
)

/** Preferences and the API key. Small and read often, so kept in SharedPreferences. */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val vault = KeyVault()

    /** Set once the stored key turns out not to decrypt; it then counts as no key at all. */
    @Volatile
    private var keyUnreadable = false
    private val current = MutableStateFlow(read())

    val state: StateFlow<SettingsState> = current

    /**
     * The stored API key, or null when there is none. A key that can no longer be decrypted
     * (the app's data was restored on another phone) counts as none, and the settings say so,
     * so that the person is asked for it again instead of every reading failing without a reason.
     */
    fun apiKey(): String? {
        val stored = prefs.getString(KEY_API, null) ?: return null
        val key = try {
            vault.decrypt(stored)
        } catch (e: GeneralSecurityException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
        if (keyUnreadable != (key == null)) {
            keyUnreadable = key == null
            publish()
        }
        return key
    }

    fun setApiKey(key: String?) {
        keyUnreadable = false
        prefs.edit {
            if (key.isNullOrBlank()) remove(KEY_API) else putString(KEY_API, vault.encrypt(key.trim()))
        }
        publish()
    }

    fun setMorning(time: LocalTime) {
        prefs.edit { putInt(KEY_MORNING, time.toSecondOfDay()) }
        publish()
    }

    fun setEvening(time: LocalTime) {
        prefs.edit { putInt(KEY_EVENING, time.toSecondOfDay()) }
        publish()
    }

    fun setFocus(session: FocusSession?) {
        prefs.edit {
            if (session == null) {
                remove(KEY_FOCUS_TASK).remove(KEY_FOCUS_END)
            } else {
                putString(KEY_FOCUS_TASK, session.taskId).putLong(KEY_FOCUS_END, session.endsAt)
            }
        }
        publish()
    }

    /** The last moment up to which reminders have been shown; 0 before the first run. */
    var lastReminderCheck: Long
        get() = prefs.getLong(KEY_LAST_CHECK, 0)
        set(value) = prefs.edit { putLong(KEY_LAST_CHECK, value) }

    private fun publish() {
        current.value = read()
    }

    private fun read(): SettingsState {
        val focusTask = prefs.getString(KEY_FOCUS_TASK, null)
        return SettingsState(
            hasApiKey = prefs.contains(KEY_API) && !keyUnreadable,
            morning = LocalTime.ofSecondOfDay(prefs.getInt(KEY_MORNING, DEFAULT_MORNING.toSecondOfDay()).toLong()),
            evening = LocalTime.ofSecondOfDay(prefs.getInt(KEY_EVENING, DEFAULT_EVENING.toSecondOfDay()).toLong()),
            focus = focusTask?.let { FocusSession(it, prefs.getLong(KEY_FOCUS_END, 0)) },
        )
    }

    companion object {
        val DEFAULT_MORNING: LocalTime = LocalTime.of(7, 30)
        val DEFAULT_EVENING: LocalTime = LocalTime.of(21, 0)

        private const val KEY_API = "api_key"
        private const val KEY_MORNING = "morning"
        private const val KEY_EVENING = "evening"
        private const val KEY_FOCUS_TASK = "focus_task"
        private const val KEY_FOCUS_END = "focus_end"
        private const val KEY_LAST_CHECK = "last_reminder_check"
    }
}
