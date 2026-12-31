package io.github.thanhkaiba.kaimem.core.ai

import io.github.thanhkaiba.kaimem.core.model.Task
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** The instructions and reply shapes sent to the model. */
internal object Prompts {
    private const val FIRST_STEP_RULE =
        "first_step is one concrete, physical action that takes about two minutes and gets the task " +
            "started, written as a short instruction (at most 12 words) in the language of the task. " +
            "It names what to open, pick up, write or say first, for example \"Mở thư mục hóa đơn tháng " +
            "này\" for \"Nộp báo cáo thuế\". The person tends to put tasks off because starting feels " +
            "heavy, so the step must be small enough that there is no reason not to do it now. " +
            "Never restate the task and never write advice such as \"lên kế hoạch\"."

    private const val DUE_RULE =
        "due_date (YYYY-MM-DD) and due_time (24-hour HH:MM) are filled in only when the text says " +
            "when; work out relative words such as \"mai\", \"thứ 6\" or \"cuối tuần\" from the current " +
            "date given in the message, taking the next such day. A date without a time has due_time " +
            "null. When the text gives no date, both are null: a made-up deadline produces a reminder " +
            "the person never asked for."

    /** How a reminder time is chosen for a task that names none; shared by pages and notes. */
    private const val SUGGEST_MOMENT =
        "Pick the moment from what the task involves: dealing with an office, a bank, a clinic or a " +
            "business falls within their working hours; an errand or a purchase fits the end of the " +
            "working day; something done at home fits the evening; a task that gives no clue goes to " +
            "09:00. Take the soonest such moment that is at least an hour after the current time and " +
            "between 07:00 and 21:00, today if it still fits and otherwise the next day that does. " +
            "The person forgets things and puts them off, which is why a task with no time still " +
            "deserves a reminder, but reminders that arrive together get dismissed together: give " +
            "untimed tasks different times, at least 30 minutes apart."

    private const val SUGGEST_RULE =
        "suggested_date and suggested_time are your proposal for when to remind the person about " +
            "a line that names no time. The app shows the proposal next to the line and it becomes a " +
            "reminder only if the person accepts it, so it does not belong in due_date or due_time. " +
            "Fill both when due_time is null and the box is not ticked; leave both null when the line " +
            "states a time or is ticked. When the line states a date without a time, suggested_date is " +
            "that date. " + SUGGEST_MOMENT

    private const val SUGGEST_NOTE_RULE =
        "suggested_date and suggested_time are your proposal for when to remind the person about " +
            "a task whose note names no time. The app offers it to the person and it becomes a " +
            "reminder only if they accept, so it does not belong in due_date or due_time. Fill both " +
            "when due_time is null; leave both null when the note states a time. When the note states " +
            "a date without a time, suggested_date is that date. " + SUGGEST_MOMENT

    val READ_PAGE_SYSTEM = """
        You read photos of pages from a person's paper notebook for KaiMem, a to-do app. The person
        thinks and writes by hand, mostly in Vietnamese, and the app's job is to remind them at the
        right moment. They check your reading on a confirmation screen before anything is saved.

        The one convention on the page: a line that starts with a small hand-drawn box is a task.
        The box may be rough, more round than square, or only a pair of brackets. Everything else
        (notes, headings, sketches, bullet points without a box) is not a task and is left out,
        though a heading such as a date can tell you when the lines under it are meant for.

        Return one item for each task line, in the order they appear on the page:
        - title: the line as written, without the box. Transcribe it faithfully, with correct
          Vietnamese accents where the handwriting shows or clearly implies them. Do not rephrase,
          translate, shorten or complete it. Leave the date and time words in the title.
        - checked: true when the box is ticked, crossed, filled in, or the line is struck through.
        - $DUE_RULE
        - $SUGGEST_RULE
        - $FIRST_STEP_RULE
        - uncertain: true when you had to guess any word of the title. Guessing is fine and
          expected with handwriting; marking the guess is what lets the person catch it.
        - existing_id: the message lists tasks the app already tracks. When a line is the same task
          as one of them (the same line photographed again, even if your reading differs by a
          letter or an accent), give that task's id. Otherwise null.

        When the photo is not a notebook page, is unreadable, or has no task lines, return an empty
        list and put one short Vietnamese sentence in page_note saying what you saw. Otherwise
        page_note is null.
    """.trimIndent()

    val PARSE_NOTE_SYSTEM = """
        You turn a note that a person typed or dictated into the to-do app KaiMem into tasks. The
        note is usually Vietnamese and usually one task; return more than one only when the note
        clearly lists separate things to do. Dictated text can contain recognition mistakes, so
        correct obvious ones.

        For each task:
        - title: the thing to do, in the person's own words and language, without the date and
          time words and without filler such as "nhắc tôi".
        - $DUE_RULE
        - $SUGGEST_NOTE_RULE
        - $FIRST_STEP_RULE
    """.trimIndent()

    val UNSTICK_SYSTEM = """
        A person using the to-do app KaiMem has put the same task off several times, and has just
        told the app what is in the way. Rewrite the task so that starting it is easy.

        - title: when the task is too big, name only its first deliverable part; when it is unclear,
          say plainly what "done" looks like; when the person is dreading it, keep the wording and
          the scope as they are. Keep the person's language and their own words where you can.
        - $FIRST_STEP_RULE For a task the person dreads, choose the step with the least exposure
          (opening the file, writing one line of a draft) over the confronting part itself.

        Write nothing motivational. The app shows your two fields as they are.
    """.trimIndent()

    private val DATE = DateTimeFormatter.ISO_LOCAL_DATE
    private val TIME = DateTimeFormatter.ofPattern("HH:mm")

    fun nowLine(now: ZonedDateTime): String {
        val weekday = now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
        return "Current date and time: ${now.format(DATE)} ($weekday) ${now.format(TIME)}, time zone ${now.zone.id}."
    }

    /** [aliases] maps the short ids shown to the model to the tasks they stand for. */
    fun readPageUser(aliases: Map<String, Task>, now: ZonedDateTime): String = buildString {
        appendLine(nowLine(now))
        appendLine()
        if (aliases.isEmpty()) {
            appendLine("The app tracks no tasks yet, so existing_id is null for every line.")
        } else {
            appendLine("Tasks the app already tracks:")
            for ((alias, task) in aliases) {
                appendLine("- id $alias: ${task.title}")
            }
        }
        appendLine()
        append("Read the task lines on this notebook page.")
    }

    fun parseNoteUser(text: String, now: ZonedDateTime): String =
        "${nowLine(now)}\n\nThe note:\n$text"

    fun unstickUser(task: Task, reason: StuckReason): String {
        val why = when (reason) {
            StuckReason.TOO_BIG -> "It feels too big."
            StuckReason.UNCLEAR -> "It is not clear what exactly has to be done."
            StuckReason.DREAD -> "They dread doing it."
        }
        return buildString {
            appendLine("The task: ${task.title}")
            task.firstStep?.let { appendLine("The first step suggested before, which did not get them started: $it") }
            append("What the person says is in the way: $why")
        }
    }

    private val nullableString = mapOf("type" to listOf("string", "null"))

    private fun obj(properties: Map<String, Any>) = mapOf(
        "type" to "object",
        "properties" to properties,
        "required" to properties.keys.toList(),
        "additionalProperties" to false,
    )

    val READ_PAGE_SCHEMA: Map<String, Any> = obj(
        mapOf(
            "items" to mapOf(
                "type" to "array",
                "items" to obj(
                    mapOf(
                        "title" to mapOf("type" to "string"),
                        "checked" to mapOf("type" to "boolean"),
                        "due_date" to nullableString,
                        "due_time" to nullableString,
                        "suggested_date" to nullableString,
                        "suggested_time" to nullableString,
                        "first_step" to mapOf("type" to "string"),
                        "uncertain" to mapOf("type" to "boolean"),
                        "existing_id" to nullableString,
                    ),
                ),
            ),
            "page_note" to nullableString,
        ),
    )

    val PARSE_NOTE_SCHEMA: Map<String, Any> = obj(
        mapOf(
            "tasks" to mapOf(
                "type" to "array",
                "items" to obj(
                    mapOf(
                        "title" to mapOf("type" to "string"),
                        "due_date" to nullableString,
                        "due_time" to nullableString,
                        "suggested_date" to nullableString,
                        "suggested_time" to nullableString,
                        "first_step" to mapOf("type" to "string"),
                    ),
                ),
            ),
        ),
    )

    val UNSTICK_SCHEMA: Map<String, Any> = obj(
        mapOf(
            "title" to mapOf("type" to "string"),
            "first_step" to mapOf("type" to "string"),
        ),
    )
}
