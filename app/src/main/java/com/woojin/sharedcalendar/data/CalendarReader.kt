package com.woojin.sharedcalendar.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat

/**
 * 기기(안드로이드 캘린더 제공자)에 저장된 캘린더와 일정을 읽는 도우미.
 *
 * 최소 정보 수집 원칙:
 *  - 캘린더 목록: _ID, 표시 이름, 계정 이름, 색상만 조회
 *  - 일정: 사용자가 고른 캘린더 ID 1개의 일정 중 eventId, title, startMillis, endMillis, allDay만 조회
 *  - description, attendees, location 등 민감 정보는 projection에 넣지 않아 아예 읽지 않습니다.
 */
data class DeviceCalendar(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val color: Int
)

data class LocalEvent(
    val eventId: Long,
    val title: String,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean
)

class CalendarReader(private val context: Context) {

    /** 기기에 등록된 캘린더 목록을 돌려줍니다. READ_CALENDAR 권한이 없으면 빈 목록입니다. */
    fun getCalendars(): List<DeviceCalendar> {
        if (!hasPermission(context)) return emptyList()
        val result = mutableListOf<DeviceCalendar>()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.CALENDAR_COLOR
        )
        val cursor = context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            projection,
            null,
            null,
            "${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME} ASC"
        )
        cursor?.use { c ->
            val idIndex = c.getColumnIndexOrThrow(CalendarContract.Calendars._ID)
            val nameIndex = c.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
            val accountIndex = c.getColumnIndexOrThrow(CalendarContract.Calendars.ACCOUNT_NAME)
            val colorIndex = c.getColumnIndexOrThrow(CalendarContract.Calendars.CALENDAR_COLOR)
            while (c.moveToNext()) {
                val id = c.getLong(idIndex)
                val name = c.getString(nameIndex)?.takeIf { it.isNotBlank() } ?: "(이름 없는 캘린더)"
                val account = c.getString(accountIndex) ?: ""
                val color = if (c.isNull(colorIndex)) 0xFF1E6FD9.toInt() else c.getInt(colorIndex)
                result.add(DeviceCalendar(id = id, displayName = name, accountName = account, color = color))
            }
        }
        return result
    }

    /**
     * 선택한 [calendarId] 하나에 속한, 삭제되지 않은 일정만 읽습니다.
     * 반환하는 정보는 eventId, title, startMillis, endMillis, allDay뿐입니다.
     */
    fun readEvents(calendarId: Long): List<LocalEvent> {
        if (!hasPermission(context)) return emptyList()
        val result = mutableListOf<LocalEvent>()
        val projection = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND,
            CalendarContract.Events.ALL_DAY
        )
        val selection = "${CalendarContract.Events.CALENDAR_ID} = ? AND ${CalendarContract.Events.DELETED} = 0"
        val selectionArgs = arrayOf(calendarId.toString())
        val cursor = context.contentResolver.query(
            CalendarContract.Events.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            "${CalendarContract.Events.DTSTART} ASC"
        )
        cursor?.use { c ->
            val idIndex = c.getColumnIndexOrThrow(CalendarContract.Events._ID)
            val titleIndex = c.getColumnIndexOrThrow(CalendarContract.Events.TITLE)
            val startIndex = c.getColumnIndexOrThrow(CalendarContract.Events.DTSTART)
            val endIndex = c.getColumnIndexOrThrow(CalendarContract.Events.DTEND)
            val allDayIndex = c.getColumnIndexOrThrow(CalendarContract.Events.ALL_DAY)
            while (c.moveToNext()) {
                val eventId = c.getLong(idIndex)
                val title = c.getString(titleIndex)?.trim()?.takeIf { it.isNotEmpty() } ?: "(제목 없음)"
                val start = if (c.isNull(startIndex)) 0L else c.getLong(startIndex)
                val rawEnd = if (c.isNull(endIndex)) start else c.getLong(endIndex)
                val end = if (rawEnd < start) start else rawEnd
                val allDay = c.getInt(allDayIndex) != 0
                result.add(
                    LocalEvent(
                        eventId = eventId,
                        title = title,
                        startMillis = start,
                        endMillis = end,
                        allDay = allDay
                    )
                )
            }
        }
        return result
    }

    companion object {
        fun hasPermission(context: Context): Boolean {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_CALENDAR
            ) == PackageManager.PERMISSION_GRANTED
        }
    }
}
