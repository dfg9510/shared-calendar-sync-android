package com.woojin.sharedcalendar.sync

import android.content.Context
import android.provider.CalendarContract
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.google.firebase.auth.FirebaseAuth
import com.woojin.sharedcalendar.data.AppPreferences
import com.woojin.sharedcalendar.data.CalendarReader
import java.util.concurrent.TimeUnit

/**
 * 자동 동기화 예약 담당.
 *
 *  1) 캘린더 변경 즉시 트리거: OneTimeWorkRequest + Constraints.addContentUriTrigger(CalendarContract.Events.CONTENT_URI)
 *     - 캘린더 제공자에 변화가 생기면 OS/WorkManager 배치 정책 안에서 빠르게 실행됩니다.
 *     - 한 번 실행된 OneTimeWork는 소모되므로 Worker가 끝날 때 다음 트리거를 다시 겁니다.
 *  2) 15분 주기 백업: PeriodicWorkRequest (WorkManager 최소 주기 15분)
 *     - 캘린더 변경 트리거가 놓친 변화를 보정합니다.
 */
object SyncScheduler {

    private const val TAG_SYNC = "calendar_sync"
    private const val UNIQUE_CONTENT_TRIGGER = "calendar_sync_content_trigger"
    private const val UNIQUE_PERIODIC = "calendar_sync_periodic"
    private const val UNIQUE_IMMEDIATE = "calendar_sync_immediate"

    /** 자동 동기화 켜기: 캘린더 변경 트리거 + 15분 주기 백업을 예약합니다. */
    fun enableAutoSync(context: Context) {
        val appContext = context.applicationContext
        armContentUriTrigger(appContext)
        enqueuePeriodic(appContext)
    }

    /** 자동 동기화 끄기 / 그룹 나가기 / 로그아웃: 예약된 작업을 모두 취소합니다. */
    fun disableAutoSync(context: Context) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        workManager.cancelUniqueWork(UNIQUE_CONTENT_TRIGGER)
        workManager.cancelUniqueWork(UNIQUE_PERIODIC)
        workManager.cancelUniqueWork(UNIQUE_IMMEDIATE)
    }

    /**
     * 캘린더 변경(content URI) 트리거를 겁니다.
     * 이미 대기 중인 트리거가 있으면 그대로 둡니다(ExistingWorkPolicy.KEEP).
     */
    fun armContentUriTrigger(context: Context) {
        val request = buildContentTriggerRequest()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            UNIQUE_CONTENT_TRIGGER,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    /**
     * Worker가 자기 실행이 끝난 직후 호출: 소모된 변경 트리거를 다음 변화를 위해 다시 겁니다.
     * 지금 실행 중인 작업 뒤에 이어 붙이므로(APPEND_OR_REPLACE) 자기 자신을 취소하지 않습니다.
     */
    fun rearmContentUriTriggerFromWorker(context: Context) {
        val appContext = context.applicationContext
        val prefs = AppPreferences(appContext)
        val configured = prefs.autoSyncEnabled &&
            prefs.selectedGroupId.isNotEmpty() &&
            prefs.calendarSelectionSaved && prefs.selectedCalendarIds.isNotEmpty() &&
            CalendarReader.hasPermission(appContext) &&
            FirebaseAuth.getInstance().currentUser != null
        if (!configured) return

        val request = buildContentTriggerRequest()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            UNIQUE_CONTENT_TRIGGER,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }

    /** 15분마다 실행되는 백업 동기화를 예약합니다. 이미 예약되어 있으면 KEEP이 유지합니다. */
    fun enqueuePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<CalendarSyncWorker>(15, TimeUnit.MINUTES)
            .addTag(TAG_SYNC)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    /** 대기 중인 작업과 별개로 즉시 1회 동기화 작업을 넣습니다(WorkManager 큐 경유). */
    fun enqueueImmediateSync(context: Context) {
        val request = OneTimeWorkRequestBuilder<CalendarSyncWorker>()
            .addTag(TAG_SYNC)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            UNIQUE_IMMEDIATE,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    private fun buildContentTriggerRequest() =
        OneTimeWorkRequestBuilder<CalendarSyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .addContentUriTrigger(CalendarContract.Events.CONTENT_URI, true)
                    .build()
            )
            .addTag(TAG_SYNC)
            .addTag(CalendarSyncWorker.TAG_CONTENT_TRIGGER)
            .build()
}
