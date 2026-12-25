package emirkuljanin.one.ring.ui

import emirkuljanin.one.ring.core.data.BackgroundRefresh
import emirkuljanin.one.ring.core.settings.WakeAnswer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.launch
import platform.BackgroundTasks.BGAppRefreshTaskRequest
import platform.BackgroundTasks.BGTask
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSDate
import platform.Foundation.NSError
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.darwin.dispatch_get_main_queue
import kotlin.time.Duration
import kotlin.time.DurationUnit
import kotlin.time.ExperimentalTime

/** Also in iosApp/project.yml (`BGTaskSchedulerPermittedIdentifiers`): iOS refuses any other. */
private const val SYNC_TASK = "emirkuljanin.one.ring.sync"

@OptIn(ExperimentalTime::class)
private val refresh by lazy {
    BackgroundRefresh(
        syncCoordinator = container.syncCoordinator,
        lastRingSyncAt = container.settings.syncStatus.lastRingSyncAt,
        planReminders = container.reminderPlanner::planNow,
        askFor = ::askForSync,
        wakes = container.settings.backgroundWakes,
        clock = container.clock,
    )
}

/**
 * Background sync on iOS (docs/product.md): Apple's background refresh, so iOS decides if and when it runs.
 * The Swift host calls this once, in `iOSApp.init()`: iOS accepts the handler only before the launch has finished.
 * The rules are in [BackgroundRefresh]. This file only talks to iOS.
 */
@Suppress("unused") // called from iOSApp.swift
fun startBackgroundSync() {
    // On the main queue: a run can be the first thing in a new process, and then it builds the container.
    BGTaskScheduler.sharedScheduler.registerForTaskWithIdentifier(
        SYNC_TASK,
        usingQueue = dispatch_get_main_queue(),
    ) { task -> if (task != null) runSync(task) }
    NSNotificationCenter.defaultCenter.addObserverForName(
        UIApplicationDidEnterBackgroundNotification,
        `object` = null,
        queue = NSOperationQueue.mainQueue,
    ) { _ ->
        // At once, because iOS may pause the app before the settings are read. That then replaces this request.
        askForSync(BackgroundRefresh.NEXT_AFTER)
        container.appScope.launch { refresh.onAppLeft() }
    }
}

private fun runSync(task: BGTask) {
    var wentWell = false
    val run = container.appScope.launch { wentWell = refresh.run() }
    task.expirationHandler = { run.cancel() }
    // However it ends, a cancelled run included: iOS stops an app that doesn't report back.
    run.invokeOnCompletion { task.setTaskCompletedWithSuccess(wentWell) }
}

// BGTaskSchedulerErrorCode, from Apple's BGTaskScheduler.h.
private const val UNAVAILABLE = 1L
private const val NOT_PERMITTED = 3L

/** iOS keeps one request per identifier. It refuses all of them when the user has turned background refresh off. */
@OptIn(ExperimentalForeignApi::class)
private fun askForSync(wait: Duration): WakeAnswer {
    val request = BGAppRefreshTaskRequest(SYNC_TASK)
    request.earliestBeginDate = NSDate.dateWithTimeIntervalSinceNow(wait.toDouble(DurationUnit.SECONDS))
    // Objective-C gives the reason through a pointer, which needs a place in memory: memScoped frees it.
    return memScoped {
        val error = alloc<ObjCObjectVar<NSError?>>()
        val isAccepted = BGTaskScheduler.sharedScheduler.submitTaskRequest(request, error.ptr)
        when {
            isAccepted -> WakeAnswer.Accepted
            error.value?.code == UNAVAILABLE -> WakeAnswer.Unavailable
            error.value?.code == NOT_PERMITTED -> WakeAnswer.NotPermitted
            else -> WakeAnswer.Refused
        }
    }
}
