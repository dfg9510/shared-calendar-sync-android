package com.woojin.sharedcalendar.data

import android.content.Context
import android.content.SharedPreferences

/**
 * 앱 설정값 저장소.
 *  - selectedCalendarIds: 공유할 기기 캘린더 ID 집합 (여러 개 선택 가능, 상한 없음)
 *  - calendarSelectionSaved: 캘린더 선택을 저장한 적 있는지 (저장 후 메인에서는 선택 영역을 숨기고 설정에서만 수정)
 *  - selectedGroupId: 참여 중인 그룹 문서 ID
 *  - autoSyncEnabled: 자동 동기화 ON/OFF
 *  - memberColors: 멤버(uid)별 표시 색상(ARGB Int). 이 기기에만 저장되는 개인 설정입니다.
 */
class AppPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        migrateLegacySingleCalendar()
    }

    /**
     * 구버전의 단일 선택(selected_calendar_id)을 다중 선택 집합으로 옮깁니다.
     * 이미 골라 둔 캘린더가 있으면 "저장 완료" 상태로 간주해 메인에서 선택 영역을 다시 보여주지 않습니다.
     */
    private fun migrateLegacySingleCalendar() {
        if (prefs.contains(KEY_CALENDAR_IDS)) return
        val legacyId = prefs.getLong(KEY_LEGACY_CALENDAR_ID, -1L)
        val editor = prefs.edit()
        if (legacyId != -1L) {
            editor.putStringSet(KEY_CALENDAR_IDS, setOf(legacyId.toString()))
            editor.putBoolean(KEY_CALENDAR_SELECTION_SAVED, true)
        }
        editor.remove(KEY_LEGACY_CALENDAR_ID)
        editor.remove(KEY_LEGACY_CALENDAR_NAME)
        editor.apply()
    }

    var selectedCalendarIds: Set<Long>
        get() = prefs.getStringSet(KEY_CALENDAR_IDS, emptySet())
            .orEmpty()
            .mapNotNull { it.toLongOrNull() }
            .toSet()
        set(value) {
            prefs.edit()
                .putStringSet(KEY_CALENDAR_IDS, value.map { it.toString() }.toSet())
                .apply()
        }

    var calendarSelectionSaved: Boolean
        get() = prefs.getBoolean(KEY_CALENDAR_SELECTION_SAVED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_CALENDAR_SELECTION_SAVED, value).apply()
        }

    /** 공유 해제 시 선택과 저장 상태를 모두 초기화합니다(메인에 선택 영역이 다시 나타납니다). */
    fun clearCalendarSelection() {
        prefs.edit()
            .remove(KEY_CALENDAR_IDS)
            .putBoolean(KEY_CALENDAR_SELECTION_SAVED, false)
            .apply()
    }

    var selectedGroupId: String
        get() = prefs.getString(KEY_GROUP_ID, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_GROUP_ID, value).apply()
        }

    var nickname: String
        get() = prefs.getString(KEY_NICKNAME, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_NICKNAME, value).apply()
        }

    var autoSyncEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SYNC, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_SYNC, value).apply()
        }

    var lastSyncAt: Long
        get() = prefs.getLong(KEY_LAST_SYNC, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_SYNC, value).apply()
        }

    /** 마지막 동기화 성공 여부. 아직 동기화한 적 없으면 null입니다. */
    var lastSyncSuccess: Boolean?
        get() = when (prefs.getString(KEY_LAST_SYNC_STATUS, "")) {
            "success" -> true
            "failure" -> false
            else -> null
        }
        set(value) {
            prefs.edit()
                .putString(
                    KEY_LAST_SYNC_STATUS,
                    when (value) {
                        true -> "success"
                        false -> "failure"
                        null -> ""
                    }
                )
                .apply()
        }

    /** 마지막 동기화가 실패했을 때의 이유(성공 시 빈 문자열). */
    var lastSyncError: String
        get() = prefs.getString(KEY_LAST_SYNC_ERROR, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_LAST_SYNC_ERROR, value).apply()
        }

    /** 동기화 1회의 결과를 시각·성공 여부·실패 이유와 함께 기록합니다. */
    fun recordSyncResult(success: Boolean, error: String = "", atMillis: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putLong(KEY_LAST_SYNC, atMillis)
            .putString(KEY_LAST_SYNC_STATUS, if (success) "success" else "failure")
            .putString(KEY_LAST_SYNC_ERROR, if (success) "" else error)
            .apply()
    }

    /** 범례에서 꺼 둔(숨긴) 멤버 uid 집합. 이 기기에만 저장됩니다. */
    var hiddenMemberUids: Set<String>
        get() = prefs.getStringSet(KEY_HIDDEN_MEMBERS, emptySet()).orEmpty().toSet()
        set(value) {
            prefs.edit().putStringSet(KEY_HIDDEN_MEMBERS, value).apply()
        }

    fun setMemberHidden(uid: String, hidden: Boolean) {
        hiddenMemberUids = if (hidden) hiddenMemberUids + uid else hiddenMemberUids - uid
    }

    var accountUid: String
        get() = prefs.getString(KEY_ACCOUNT_UID, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_ACCOUNT_UID, value).apply()
        }

    /** 멤버별 색상: "uid=ARGB" 문자열 집합으로 저장합니다. */
    var memberColors: Map<String, Int>
        get() = prefs.getStringSet(KEY_MEMBER_COLORS, emptySet())
            .orEmpty()
            .mapNotNull { entry ->
                val separator = entry.lastIndexOf('=')
                if (separator <= 0) {
                    null
                } else {
                    val uid = entry.substring(0, separator)
                    val argb = entry.substring(separator + 1).toIntOrNull()
                    if (argb == null) null else uid to argb
                }
            }
            .toMap()
        set(value) {
            prefs.edit()
                .putStringSet(
                    KEY_MEMBER_COLORS,
                    value.entries.map { (uid, argb) -> "$uid=$argb" }.toSet()
                )
                .apply()
        }

    fun setMemberColor(uid: String, argb: Int) {
        memberColors = memberColors + (uid to argb)
    }

    fun clearGroupSelection() {
        prefs.edit().remove(KEY_GROUP_ID).apply()
    }

    private companion object {
        const val PREFS_NAME = "shared_calendar_prefs"
        const val KEY_CALENDAR_IDS = "selected_calendar_ids"
        const val KEY_CALENDAR_SELECTION_SAVED = "calendar_selection_saved"
        // 구버전(단일 선택) 키 — 마이그레이션 후 삭제됩니다.
        const val KEY_LEGACY_CALENDAR_ID = "selected_calendar_id"
        const val KEY_LEGACY_CALENDAR_NAME = "selected_calendar_name"
        const val KEY_GROUP_ID = "selected_group_id"
        const val KEY_NICKNAME = "nickname"
        const val KEY_AUTO_SYNC = "auto_sync_enabled"
        const val KEY_LAST_SYNC = "last_sync_at"
        const val KEY_ACCOUNT_UID = "account_uid"
        const val KEY_MEMBER_COLORS = "member_colors"
        const val KEY_LAST_SYNC_STATUS = "last_sync_status"
        const val KEY_LAST_SYNC_ERROR = "last_sync_error"
        const val KEY_HIDDEN_MEMBERS = "hidden_member_uids"
    }
}
