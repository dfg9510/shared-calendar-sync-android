package com.woojin.sharedcalendar.data

import android.content.Context
import android.content.SharedPreferences

/**
 * 앱 설정값 저장소.
 *  - selectedCalendarId: 공유할 기기 캘린더 1개의 ID (-1이면 미선택)
 *  - selectedGroupId: 참여 중인 그룹 문서 ID
 *  - autoSyncEnabled: 자동 동기화 ON/OFF
 */
class AppPreferences(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var selectedCalendarId: Long
        get() = prefs.getLong(KEY_CALENDAR_ID, -1L)
        set(value) {
            prefs.edit().putLong(KEY_CALENDAR_ID, value).apply()
        }

    var selectedCalendarName: String
        get() = prefs.getString(KEY_CALENDAR_NAME, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_CALENDAR_NAME, value).apply()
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

    var accountUid: String
        get() = prefs.getString(KEY_ACCOUNT_UID, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_ACCOUNT_UID, value).apply()
        }

    fun clearGroupSelection() {
        prefs.edit().remove(KEY_GROUP_ID).apply()
    }

    private companion object {
        const val PREFS_NAME = "shared_calendar_prefs"
        const val KEY_CALENDAR_ID = "selected_calendar_id"
        const val KEY_CALENDAR_NAME = "selected_calendar_name"
        const val KEY_GROUP_ID = "selected_group_id"
        const val KEY_NICKNAME = "nickname"
        const val KEY_AUTO_SYNC = "auto_sync_enabled"
        const val KEY_LAST_SYNC = "last_sync_at"
        const val KEY_ACCOUNT_UID = "account_uid"
    }
}
