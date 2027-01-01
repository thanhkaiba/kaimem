package io.github.thanhkaiba.kaimem.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.thanhkaiba.kaimem.BuildConfigInfo
import io.github.thanhkaiba.kaimem.MainActivity
import io.github.thanhkaiba.kaimem.MainViewModel
import io.github.thanhkaiba.kaimem.R
import io.github.thanhkaiba.kaimem.core.ai.StuckReason
import io.github.thanhkaiba.kaimem.core.logic.DayPlan
import io.github.thanhkaiba.kaimem.data.Images
import kotlinx.coroutines.launch

private object Routes {
    const val NOW = "now"
    const val SCAN = "scan"
    const val TASKS = "tasks"
    const val MORNING = "morning"
    const val EVENING = "evening"
    const val FOCUS = "focus"
    const val SETTINGS = "settings"
}

/** The app: navigation between screens, the sheets above them, and the camera. */
@Composable
fun KaiMemRoot(vm: MainViewModel) {
    val context = LocalContext.current
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val nowUi by vm.nowUi.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val settings by vm.settingsState.collectAsStateWithLifecycle()
    val install by vm.install.collectAsStateWithLifecycle()
    val sheet by vm.sheet.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val notificationsOn by vm.notificationsOn.collectAsStateWithLifecycle()
    val open by vm.open.collectAsStateWithLifecycle()
    var askForKey by remember { mutableStateOf(false) }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            vm.startScan(uri)
            nav.goTo(Routes.SCAN)
        }
    }
    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        if (saved) {
            vm.startScan(android.net.Uri.fromFile(Images.captureFile(context)))
            nav.goTo(Routes.SCAN)
        }
    }
    fun openNotificationSettings() = context.startActivity(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
    )
    var askedNotificationsAt by remember { mutableLongStateOf(0L) }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.onForeground()
        // Android answers at once, without showing its dialog, when the permission was refused
        // for good. Only the system settings can turn notifications on then.
        if (!granted && SystemClock.elapsedRealtime() - askedNotificationsAt < NO_DIALOG_MILLIS) openNotificationSettings()
    }

    fun choosePhoto() = pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    /** Opens the camera for a page; a page cannot be read without an API key, so that is asked for first. */
    fun scanPage() {
        if (!settings.aiReady) {
            askForKey = true
            return
        }
        val file = Images.captureFile(context)
        file.parentFile?.mkdirs()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        try {
            takePicture.launch(uri)
        } catch (e: ActivityNotFoundException) {
            // No camera app on this device: fall back to choosing an existing photo.
            choosePhoto()
        }
    }

    fun enableNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askedNotificationsAt = SystemClock.elapsedRealtime()
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            // On older Android it is a system setting.
            openNotificationSettings()
        }
    }

    // Requests from notifications, the widget and launcher shortcuts.
    LaunchedEffect(open) {
        when (open) {
            null -> return@LaunchedEffect
            MainActivity.OPEN_SCAN -> scanPage()
            MainActivity.OPEN_QUICK -> vm.showQuickAdd()
            MainActivity.OPEN_MORNING -> nav.goTo(Routes.MORNING)
            MainActivity.OPEN_EVENING -> nav.goTo(Routes.EVENING)
            MainActivity.OPEN_FOCUS -> if (settings.focus != null) nav.goTo(Routes.FOCUS)
            // A page being read or checked is not thrown away for a notification; the task
            // is on the home screen once the page is saved.
            else -> if (scan == ScanState.Idle) nav.popBackStack(Routes.NOW, inclusive = false)
        }
        vm.openHandled()
    }

    val undoLabel = stringResource(R.string.action_undo)
    LaunchedEffect(Unit) {
        vm.messages.collect { message ->
            // A new message replaces the one showing, so an undo is never for an older action.
            snackbar.currentSnackbarData?.dismiss()
            scope.launch {
                val result = snackbar.showSnackbar(
                    message = message.text,
                    actionLabel = if (message.action != null) message.actionLabel ?: undoLabel else null,
                    // An offer needs longer to read than a confirmation.
                    duration = if (message.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
                )
                if (result == SnackbarResult.ActionPerformed) message.action?.invoke()
            }
        }
    }

    NavHost(nav, startDestination = Routes.NOW) {
        composable(Routes.NOW) {
            NowScreen(
                ui = nowUi,
                snackbar = snackbar,
                onStartFive = {
                    vm.startFocus(it)
                    nav.goTo(Routes.FOCUS)
                },
                onDone = { vm.done(it) },
                onLater = { vm.later(it) },
                onDrop = { vm.drop(it) },
                onEdit = { vm.showEdit(it) },
                onAcceptSuggestion = { vm.acceptSuggestion(it) },
                onDismissSuggestion = { vm.dismissSuggestion(it) },
                onScan = ::scanPage,
                onQuick = { vm.showQuickAdd() },
                onOpenTasks = { nav.goTo(Routes.TASKS) },
                onOpenDayStep = { nav.goTo(if (it == DayStep.MORNING) Routes.MORNING else Routes.EVENING) },
                onOpenSettings = { nav.goTo(Routes.SETTINGS) },
                onEnableNotifications = ::enableNotifications,
            )
        }
        composable(Routes.SCAN) {
            // Nothing to show (the app was restarted mid-scan, or the scan was saved): go back.
            // Checked against the current destination because this screen is still composed for a
            // moment after another one has been opened over it, and would close that one instead.
            LaunchedEffect(scan) {
                if (scan == ScanState.Idle && nav.currentDestination?.route == Routes.SCAN) nav.popBackStack()
            }
            var confirmDiscard by remember { mutableStateOf(false) }
            val leave = {
                val current = scan
                when {
                    // A reading with something in it took a photo and a wait to get: ask first.
                    current is ScanState.Review && (current.drafts.isNotEmpty() || current.completed.isNotEmpty()) -> confirmDiscard = true
                    current == ScanState.Idle -> if (nav.currentDestination?.route == Routes.SCAN) nav.popBackStack()
                    else -> vm.cancelScan()
                }
                Unit
            }
            BackHandler(onBack = leave)
            if (confirmDiscard) {
                AlertDialog(
                    onDismissRequest = { confirmDiscard = false },
                    title = { Text(stringResource(R.string.scan_discard_title)) },
                    text = { Text(stringResource(R.string.scan_discard_text)) },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmDiscard = false
                            vm.cancelScan()
                        }) { Text(stringResource(R.string.scan_discard_confirm)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.scan_discard_keep)) }
                    },
                )
            }
            ScanScreen(
                state = scan,
                today = now.toLocalDate(),
                onCancel = leave,
                onRetry = { vm.retryScan() },
                onPickImage = ::choosePhoto,
                onOpenSettings = {
                    // Settings replaces this screen before the reading is dropped.
                    nav.navigate(Routes.SETTINGS) {
                        popUpTo(Routes.SCAN) { inclusive = true }
                        launchSingleTop = true
                    }
                    vm.cancelScan()
                },
                onToggleDraft = { vm.toggleDraft(it) },
                onChangeDraft = { key, draft -> vm.changeDraft(key, draft) },
                onToggleCompleted = { vm.toggleCompleted(it) },
                onConfirm = { vm.confirmScan() },
            )
        }
        composable(Routes.TASKS) {
            TasksScreen(
                tasks = tasks,
                now = now,
                snackbar = snackbar,
                onBack = { nav.popBackStack() },
                onToggleDone = { task, checked -> if (checked) vm.done(task) else vm.reopen(task) },
                onEdit = { vm.showEdit(it) },
                onQuick = { vm.showQuickAdd() },
                onOpenDayStep = { nav.goTo(if (it == DayStep.MORNING) Routes.MORNING else Routes.EVENING) },
            )
        }
        composable(Routes.MORNING) {
            // Worked out once on entry, so rows do not jump around while the person is choosing.
            val candidates = remember { DayPlan.suggest(tasks, now, count = 8) }
            val timed = remember { DayPlan.timedToday(tasks, now) }
            MorningScreen(
                candidates = candidates,
                timedToday = timed,
                today = now.toLocalDate(),
                onBack = { nav.popBackStack() },
                onConfirm = {
                    vm.planDay(it)
                    nav.popBackStack(Routes.NOW, inclusive = false)
                },
            )
        }
        composable(Routes.EVENING) {
            EveningScreen(
                doneToday = DayPlan.doneToday(tasks, now),
                leftOver = DayPlan.leftOver(tasks, now),
                snackbar = snackbar,
                onBack = { nav.popBackStack() },
                onScan = ::scanPage,
                onTomorrow = { vm.moveToTomorrow(it) },
                onSplit = { vm.stuckReason(it, StuckReason.TOO_BIG) },
                onDrop = { vm.drop(it) },
            )
        }
        composable(Routes.FOCUS) {
            val session = settings.focus
            val task = session?.let { s -> tasks.firstOrNull { it.id == s.taskId } }
            // The session ended (task done, or stopped): leave the screen.
            LaunchedEffect(session == null) { if (session == null) nav.popBackStack(Routes.NOW, inclusive = false) }
            // Follows what the person can see, not what is composed: with the phone locked or
            // another app in front, the end of the five minutes has to arrive as a notification.
            LifecycleStartEffect(Unit) {
                vm.setFocusVisible(true)
                onStopOrDispose { vm.setFocusVisible(false) }
            }
            BackHandler { vm.stopFocus(task) }
            if (session != null && task != null) {
                FocusScreen(
                    task = task,
                    endsAt = session.endsAt,
                    totalMillis = MainViewModel.FOCUS_MILLIS,
                    clock = System::currentTimeMillis,
                    onDone = { vm.done(task) },
                    onMore = { vm.extendFocus() },
                    onStop = { vm.stopFocus(task) },
                )
            }
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                state = settings,
                install = install,
                notificationsOn = notificationsOn,
                version = BuildConfigInfo.version(context),
                onBack = { nav.popBackStack() },
                onSaveKey = { vm.saveApiKey(it) },
                onRemoveKey = { vm.removeApiKey() },
                onInstall = { vm.installClaudeCode() },
                onMorning = { vm.setMorning(it) },
                onEvening = { vm.setEvening(it) },
                onEnableNotifications = ::enableNotifications,
            )
        }
    }

    SheetHost(
        sheet = sheet,
        now = now,
        morning = settings.morning,
        aiReady = settings.aiReady,
        actions = SheetActions(
            dismiss = { vm.dismissSheet() },
            quickAdd = { vm.quickAdd(it) },
            snooze = { task, choice, counts -> vm.snooze(task, choice, counts) },
            stuckReason = { task, reason -> vm.stuckReason(task, reason) },
            notNow = { vm.notNow(it) },
            acceptProposal = { vm.acceptProposal(it) },
            keepAsIs = { vm.keepAsIs(it) },
            saveEdit = { task, title, step, date, time -> vm.saveEdit(task, title, step, date, time) },
            drop = { vm.drop(it) },
        ),
    )

    if (askForKey) {
        AlertDialog(
            onDismissRequest = { askForKey = false },
            title = { Text(stringResource(R.string.key_needed_title)) },
            text = { Text(stringResource(R.string.key_needed_text)) },
            confirmButton = {
                TextButton(onClick = {
                    askForKey = false
                    nav.goTo(Routes.SETTINGS)
                }) { Text(stringResource(R.string.notice_key_action)) }
            },
            dismissButton = { TextButton(onClick = { askForKey = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** A permission answer faster than this came without a dialog: no person taps that quickly. */
private const val NO_DIALOG_MILLIS = 350L

/** Goes to [route] without stacking a second copy when it is already showing. */
private fun NavHostController.goTo(route: String) {
    navigate(route) { launchSingleTop = true }
}
