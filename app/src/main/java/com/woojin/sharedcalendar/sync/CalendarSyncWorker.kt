package com.woojin.sharedcalendar.sync

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.woojin.sharedcalendar.data.AppPreferences
import com.woojin.sharedcalendar.data.CalendarReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** 동기화 결과 요약 */
data class SyncOutcome(
    val uploaded: Int = 0,
    val deleted: Int = 0,
    val skippedReason: String? = null
)

/** batch에 넣을 쓰기/지우기 작업 한 건 */
private class SyncOp(
    val delete: Boolean,
    val docId: String,
    val data: Map<String, Any?>?
)

/**
 * 캘린더 동기화 작업(WorkManager).
 *  - 캘린더 내용 변경(content URI trigger) 또는 15분 주기 백업 작업이 이 Worker를 깨웁니다.
 *  - 저장된 selectedCalendarIds(여러 개)의 일정만 읽어서
 *    groups/{groupId}/events/{uid}_{calendarId}_{eventId}_{startMillis} 문서로 upsert하고,
 *    로컬에서 사라진(삭제된) 내 일정 문서는 Firestore에서 정리합니다.
 */
class CalendarSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val outcome = performSync(applicationContext)
            Log.d(TAG, "sync done: uploaded=${outcome.uploaded}, deleted=${outcome.deleted}, skipped=${outcome.skippedReason}")
            // 캘린더 변경으로 실행된 작업이라면 다음 변경을 감지할 수 있게 트리거를 다시 겁니다.
            if (tags.contains(TAG_CONTENT_TRIGGER)) {
                SyncScheduler.rearmContentUriTriggerFromWorker(applicationContext)
            }
            Result.success()
        } catch (e: Exception) {
            Log.w(TAG, "sync failed (attempt ${runAttemptCount + 1})", e)
            AppPreferences(applicationContext).recordSyncResult(
                success = false,
                error = e.localizedMessage ?: "동기화에 실패했습니다."
            )
            if (runAttemptCount < MAX_RETRY) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val TAG = "CalendarSyncWorker"
        const val TAG_CONTENT_TRIGGER = "content_trigger"
        private const val MAX_RETRY = 3
        private const val MAX_TITLE_LENGTH = 200
        private const val MAX_OWNER_NAME_LENGTH = 30
        private const val COLLECTION_GROUPS = "groups"
        private const val COLLECTION_EVENTS = "events"
        private const val BATCH_LIMIT = 400

        /**
         * 실제 동기화 1회 수행. Worker와 "지금 바로 동기화" 버튼이 함께 사용합니다.
         * 설정이 없거나 권한이 없으면 아무것도 하지 않고 skippedReason을 돌려줍니다.
         */
        suspend fun performSync(context: Context): SyncOutcome = withContext(Dispatchers.IO) {
            val appContext = context.applicationContext
            val prefs = AppPreferences(appContext)
            val calendarIds = prefs.selectedCalendarIds
            val groupId = prefs.selectedGroupId
            val uid = FirebaseAuth.getInstance().currentUser?.uid

            if (uid == null) {
                prefs.recordSyncResult(success = false, error = "로그인이 필요합니다.")
                return@withContext SyncOutcome(skippedReason = "로그인이 필요합니다.")
            }
            if (groupId.isEmpty()) {
                prefs.recordSyncResult(success = false, error = "참여 중인 그룹이 없습니다.")
                return@withContext SyncOutcome(skippedReason = "참여 중인 그룹이 없습니다.")
            }
            if (!prefs.calendarSelectionSaved) {
                prefs.recordSyncResult(success = false, error = "공유할 캘린더가 선택되지 않았습니다.")
                return@withContext SyncOutcome(skippedReason = "공유할 캘린더가 선택되지 않았습니다.")
            }
            if (!CalendarReader.hasPermission(appContext)) {
                prefs.recordSyncResult(success = false, error = "캘린더 읽기 권한이 없습니다.")
                return@withContext SyncOutcome(skippedReason = "캘린더 읽기 권한이 없습니다.")
            }

            val reader = CalendarReader(appContext)
            // 선택한 캘린더들의 최소 정보(calendarId, eventId, title, start, end, allDay)만 읽습니다.
            // 선택을 모두 해제한 경우(calendarIds가 비어 있음)에는 내 기존 문서를 정리만 합니다.
            val localEvents = reader.readEvents(calendarIds)

            val db = FirebaseFirestore.getInstance()
            val eventsCol = db.collection(COLLECTION_GROUPS)
                .document(groupId)
                .collection(COLLECTION_EVENTS)

            // 이 그룹에서 내가 올린 기존 문서들
            val existingMine = eventsCol.whereEqualTo("ownerUid", uid).get().await().documents

            val ownerName = prefs.nickname.ifBlank {
                FirebaseAuth.getInstance().currentUser?.displayName?.ifBlank { "멤버" } ?: "멤버"
            }.take(MAX_OWNER_NAME_LENGTH)
            val now = System.currentTimeMillis()

            // 쓸 작업과 지울 작업을 모아 400개 단위로 나눠 batch 커밋합니다.
            val ops = mutableListOf<SyncOp>()
            val localDocIds = mutableSetOf<String>()
            // 같은 일정이 중복 조회돼도 문서 ID가 같으므로 한 번만 씁니다(중복 방지).
            val uniqueLocalEvents = localEvents.distinctBy {
                "${uid}_${it.calendarId}_${it.eventId}_${it.startMillis}"
            }
            for (event in uniqueLocalEvents) {
                // 캘린더+일정+회차 시작 시각으로 문서 ID를 만들어 반복 일정 회차끼리 겹치지 않게 합니다.
                val docId = "${uid}_${event.calendarId}_${event.eventId}_${event.startMillis}"
                localDocIds.add(docId)
                val data = mutableMapOf<String, Any?>(
                    "ownerUid" to uid,
                    "ownerName" to ownerName,
                    "calendarId" to event.calendarId,
                    "eventId" to event.eventId,
                    "title" to event.title.take(MAX_TITLE_LENGTH),
                    "startMillis" to event.startMillis,
                    "endMillis" to event.endMillis,
                    "allDay" to event.allDay,
                    "isHoliday" to event.isHoliday,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                // 캘린더 기본 색상이 있을 때만 실어 보냅니다(없으면 받는 쪽이 기본 지정 색상 사용).
                event.calendarColor?.let { data["calendarColor"] = it }
                ops.add(SyncOp(delete = false, docId = docId, data = data))
            }
            // 로컬에 없는 문서(삭제된 일정, 선택 해제한 캘린더, 조회 범위를 벗어난 일정,
            // 구버전 문서 ID 형식)는 서버에서 정리합니다.
            for (doc in existingMine) {
                if (doc.id !in localDocIds) {
                    ops.add(SyncOp(delete = true, docId = doc.id, data = null))
                }
            }

            var uploaded = 0
            var deleted = 0
            if (ops.isNotEmpty()) {
                for (chunk in ops.chunked(BATCH_LIMIT)) {
                    val batch = db.batch()
                    for (op in chunk) {
                        val docRef = eventsCol.document(op.docId)
                        if (op.delete) {
                            batch.delete(docRef)
                            deleted++
                        } else {
                            batch.set(docRef, op.data!!, SetOptions.merge())
                            uploaded++
                        }
                    }
                    batch.commit().await()
                }
            }

            prefs.recordSyncResult(success = true, atMillis = now)
            SyncOutcome(uploaded = uploaded, deleted = deleted)
        }
    }
}
