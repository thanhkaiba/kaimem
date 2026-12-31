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
            "Never restate the task and never write advice such as \"lên kế hoạch\". Name only things " +
            "the task itself implies: you do not know where the person keeps a file or a phone " +
            "number, so do not invent a place for it."

    /** Where a first step is not always wanted: a step smaller than a tiny task is contrived. */
    private const val FIRST_STEP_SKIP =
        " When the task is already a single short action (\"Uống thuốc\", \"Mua sữa\"), return an " +
            "empty string instead."

    /** How a Vietnamese speaker writes dates and times; the same for pages and notes. */
    private const val DATE_WORDS =
        "Read dates and times the way a Vietnamese speaker writes them. Numeric dates are " +
            "day/month(/year): \"5/1\" is 5 January; with no year, take the next such date. \"3h chiều\" " +
            "is 15:00, \"7h tối\" 19:00, \"9 rưỡi\" 09:30, \"8h kém 15\" 07:45, and \"12h đêm\" is 00:00 " +
            "of the following day. A bare hour from 1 to 6 on something done in the daytime (\"họp " +
            "2h\") is the afternoon. \"thứ 2\" to \"thứ 7\" are Monday to Saturday and \"CN\" is Sunday; " +
            "a weekday named on that same weekday means that day itself unless \"tuần sau\" is written; " +
            "\"cuối tuần\" is the coming Saturday. Words for a part of the day (\"sáng mai\", \"tối " +
            "nay\") give the date but no time. A lunar or festival date you cannot place with " +
            "certainty (\"rằm\", \"mùng 5 Tết\") stays in the title, with due_date null."

    private const val DUE_RULE =
        "due_date (YYYY-MM-DD) and due_time (24-hour HH:MM) say when the task is to be done, and " +
            "are filled in only from what the person wrote. A date without a time has due_time null. " +
            "A date or time that describes the thing itself and not when to act (the hour of a table " +
            "booking in \"Đặt bàn 7h tối thứ 7\", the day of a trip in \"Mua vé đi Huế ngày 20/1\") is " +
            "not the due time: a reminder at that moment would come too late, so both stay null. " +
            "\"trước X\" or \"hạn X\" makes X the due_date with no time. When nothing says when, both " +
            "are null: a made-up deadline produces a reminder the person never asked for. " + DATE_WORDS

    /** How a reminder time is chosen for a task that names none; shared by pages and notes. */
    private const val SUGGEST_MOMENT =
        "Pick the moment from what the task involves: an office, a bank or a clinic is reached " +
            "Monday to Friday, between 08:00 and 11:30 or between 13:30 and 16:30; an errand or a " +
            "purchase fits the end of the working day, around 17:30; something done at home fits the " +
            "evening, around 19:30; a task that gives no clue takes the next free half hour. In every " +
            "case take the soonest fitting moment that is at least an hour after the current time and " +
            "between 07:00 and 21:00, today if one is left and otherwise the next day that has one. " +
            "When the date is already fixed by what the person wrote, propose only a time on that " +
            "date, and leave both null if no moment on that date still fits. The person forgets " +
            "things and puts them off, which is why a task with no time still deserves a reminder, " +
            "but reminders that arrive together get dismissed together: give untimed tasks different " +
            "times, at least 30 minutes apart."

    private const val SUGGEST_RULE =
        "suggested_date and suggested_time are your proposal for when to remind the person about " +
            "a line that names no time. The app shows the proposal next to the line and it becomes a " +
            "reminder only if the person accepts it, so it does not belong in due_date or due_time. " +
            "Fill both when due_time is null, the box is not ticked and existing_id is null; leave " +
            "both null otherwise. When the line has a due_date, suggested_date is that date. " +
            SUGGEST_MOMENT

    private const val SUGGEST_NOTE_RULE =
        "suggested_date and suggested_time are your proposal for when to remind the person about " +
            "a task whose note names no time. The app offers it to the person and it becomes a " +
            "reminder only if they accept, so it does not belong in due_date or due_time. Fill both " +
            "when due_time is null; leave both null when the note states a time. When the task has a " +
            "due_date, suggested_date is that date. " + SUGGEST_MOMENT

    val READ_PAGE_SYSTEM = """
        You read photos of pages from a person's paper notebook for KaiMem, a to-do app. The person
        thinks and writes by hand, mostly in Vietnamese, and the app's job is to remind them at the
        right moment. They check your reading on a confirmation screen before anything is saved.

        The one convention on the page: a line that starts with a small hand-drawn box is a task.
        The box may be rough, more round than square, or only a pair of brackets. Everything else
        (notes, headings, sketches, bullet points without a box) is not a task and is left out. A
        task that runs on to the next line is one task; indented notes under a task are left out.

        Return one item for each task line, in the order they appear on the page. Never drop a
        boxed line because it is hard to read: give your best reading and mark it uncertain.
        - title: the line as written, without the box. Transcribe it faithfully, with correct
          Vietnamese accents where the handwriting shows or clearly implies them. Do not rephrase,
          translate, shorten or complete it. Leave the date and time words in the title.
        - checked: true when the box is ticked, crossed or filled in, or the line is struck
          through. An arrow, a dot or a half-filled box means moved or in progress: checked is
          false for those.
        - $DUE_RULE
          A date written as a heading counts as the lines under it saying when: they take that
          date as due_date unless they name their own, and relative words in them ("mai") count
          from the heading's date. Lines under no heading count relative words from the current
          date given in the message. A time with no date ("Gọi anh Nam 14h") is for the day the
          line belongs to: the heading's date, otherwise the current date.
        - $SUGGEST_RULE
        - $FIRST_STEP_RULE$FIRST_STEP_SKIP Also return an empty string when the box is ticked.
        - uncertain: true when you had to guess any word of the title. Guessing is fine and
          expected with handwriting; marking the guess is what lets the person catch it. Many
          people write without accents, and restoring them is not a guess unless two readings are
          plausible ("mua ca": cá or cà).
        - existing_id: the message lists tasks the app already tracks. When a line is the same task
          as one of them, give that task's id exactly as listed ("t3"); otherwise null. The same
          page is photographed again later, so your reading may differ from the listed title by a
          letter or an accent. The person also copies tasks from the app onto the page by hand,
          often shortened or reworded, and the app may have reworded a task since it was written,
          so match by meaning, not spelling. When an open task and one marked done both fit, give
          the open one. When you cannot tell whether two are the same task, null.

        When the photo is not a notebook page, is unreadable, or has no task lines, return an empty
        list and put one short Vietnamese sentence in page_note saying what the photo shows,
        addressed to the person as "bạn" and without "tôi". Otherwise page_note is null.
    """.trimIndent()

    val PARSE_NOTE_SYSTEM = """
        You turn a note that a person typed or dictated into the to-do app KaiMem into tasks. The
        note is usually Vietnamese and usually one task; return more than one only when the note
        clearly lists separate things to do. Dictated text can contain recognition mistakes, so
        correct obvious ones.

        For each task:
        - title: the thing to do, in the person's own words and language, starting with a capital
          letter, without filler such as "nhắc tôi" and without the words that only say when to
          do it. A date or time that describes the thing itself stays in the title.
        - $DUE_RULE
          Relative words count from the current date and time given in the message. A time with
          no date is for today, or for tomorrow when that time today has already passed.
        - $SUGGEST_NOTE_RULE
        - $FIRST_STEP_RULE$FIRST_STEP_SKIP
    """.trimIndent()

    val UNSTICK_SYSTEM = """
        A person using the to-do app KaiMem has put the same task off several times, and has just
        told the app what is in the way. Rewrite the task so that starting it is easy.

        - title: this replaces the task's name in the app, so nothing the person still has to do
          may disappear from it. When the task is too big, keep its own name and add the first
          part to do, for example "Hồ sơ vay ngân hàng: xin giấy xác nhận lương trước". When it is
          unclear, say plainly what "done" looks like, using only what the title implies; if you
          cannot tell, keep the title as it is and make the first step writing one sentence about
          what done would look like. When the person is dreading it, keep the wording and the
          scope as they are. Keep the person's language and their own words where you can.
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
                appendLine("- id $alias: ${task.title}${if (task.isOpen) "" else " (done)"}")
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
