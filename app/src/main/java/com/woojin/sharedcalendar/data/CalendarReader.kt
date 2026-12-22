package com.woojin.sharedcalendar.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.ZoneId

/**
 * 기기(안드로이드 캘린더 제공자)에 저장된 캘린더와 일정을 읽는 도우미.
 *
 * 최소 정보 수집 원칙:
 *  - 캘린더 목록: _ID, 표시 이름, 계정 이름, 색상만 조회
 *  - 일정: 사용자가 고른 캘린더들의 일정 중 calendarId, eventId, title, startMillis, endMillis, allDay만 조회
 *  - description, attendees, location 등 민감 정보는 projection에 넣지 않아 아예 읽지 않습니다.
 *
 * 조회 범위: 오늘 기준 최근 1년 ~ 앞으로 1년.
 *  - CalendarContract.Instances를 사용하므로 반복 일정이 회차별로 펼쳐져 각 회차가 개별 일정으로 공유됩니다.
 *  - 범위를 벗어난 과거 일정은 동기화 때 서버에서도 정리됩니다.
 */
data class DeviceCalendar(
    val id: Long,
    val displayName: String,
    val accountName: String,
    /** 캘린더 기본 색상(ARGB). 기기에 색상이 없으면 null입니다. */
    val color: Int?,
    /** 공휴일 캘린더인지 여부. 일정이 아니라 날짜 칸 음영으로 표시합니다. */
    val isHoliday: Boolean = false
)

data class LocalEvent(
    val calendarId: Long,
    val eventId: Long,
    val title: String,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
    /** 속한 캘린더의 기본 색상(ARGB). 없으면 null입니다. */
    val calendarColor: Int? = null,
    /** 공휴일 캘린더의 일정인지 여부 */
    val isHoliday: Boolean = false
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
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.NAME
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
            val nameColumnIndex = c.getColumnIndex(CalendarContract.Calendars.NAME)
            while (c.moveToNext()) {
                val id = c.getLong(idIndex)
                val name = c.getString(nameIndex)?.takeIf { it.isNotBlank() } ?: "(이름 없는 캘린더)"
                val account = c.getString(accountIndex) ?: ""
                val rawColor = if (c.isNull(colorIndex)) null else c.getInt(colorIndex)
                // 0(투명/미지정)은 색상 없음으로 취급합니다.
                val color = rawColor?.takeIf { it != 0 }
                val calendarName = if (nameColumnIndex >= 0) c.getString(nameColumnIndex) ?: "" else ""
                result.add(
                    DeviceCalendar(
                        id = id,
                        displayName = name,
                        accountName = account,
                        color = color,
                        isHoliday = isHolidayCalendar(name, account, calendarName)
                    )
                )
            }
        }
        return result
    }

    /**
     * 선택한 [calendarIds]에 속한 일정을 최근 1년 ~ 앞으로 1년 범위에서 읽습니다.
     * Instances 조회라 반복 일정은 회차별로 펼쳐집니다.
     * 반환하는 정보는 calendarId, eventId, title, startMillis, endMillis, allDay뿐입니다.
     */
    fun readEvents(calendarIds: Collection<Long>): List<LocalEvent> {
        if (!hasPermission(context) || calendarIds.isEmpty()) return emptyList()

        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val rangeStart = today.minusYears(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val rangeEnd = today.plusYears(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val uriBuilder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(uriBuilder, rangeStart)
        ContentUris.appendId(uriBuilder, rangeEnd)

        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY
        )
        val placeholders = calendarIds.joinToString(",") { "?" }
        val selection = "${CalendarContract.Instances.CALENDAR_ID} IN ($placeholders)"
        val selectionArgs = calendarIds.map { it.toString() }.toTypedArray()

        // 선택한 캘린더의 기본 색상과 공휴일 여부를 일정에 함께 실어 보냅니다.
        val calendarMeta = getCalendars().filter { it.id in calendarIds }.associateBy { it.id }

        val result = mutableListOf<LocalEvent>()
        val seen = mutableSetOf<String>()
        val cursor = context.contentResolver.query(
            uriBuilder.build(),
            projection,
            selection,
            selectionArgs,
            "${CalendarContract.Instances.BEGIN} ASC"
        )
        cursor?.use { c ->
            val eventIdIndex = c.getColumnIndexOrThrow(CalendarContract.Instances.EVENT_ID)
            val calendarIdIndex = c.getColumnIndexOrThrow(CalendarContract.Instances.CALENDAR_ID)
            val titleIndex = c.getColumnIndexOrThrow(CalendarContract.Instances.TITLE)
            val beginIndex = c.getColumnIndexOrThrow(CalendarContract.Instances.BEGIN)
            val endIndex = c.getColumnIndexOrThrow(CalendarContract.Instances.END)
            val allDayIndex = c.getColumnIndexOrThrow(CalendarContract.Instances.ALL_DAY)
            while (c.moveToNext() && result.size < MAX_EVENTS) {
                val calendarId = c.getLong(calendarIdIndex)
                val eventId = c.getLong(eventIdIndex)
                val start = if (c.isNull(beginIndex)) 0L else c.getLong(beginIndex)
                // 같은 회차가 중복 반환되는 경우를 대비한 중복 제거
                if (!seen.add("${calendarId}_${eventId}_$start")) continue
                val title = c.getString(titleIndex)?.trim()?.takeIf { it.isNotEmpty() } ?: "(제목 없음)"
                val rawEnd = if (c.isNull(endIndex)) start else c.getLong(endIndex)
                val end = if (rawEnd < start) start else rawEnd
                val allDay = c.getInt(allDayIndex) != 0
                result.add(
                    LocalEvent(
                        calendarId = calendarId,
                        eventId = eventId,
                        title = title,
                        startMillis = start,
                        endMillis = end,
                        allDay = allDay,
                        calendarColor = calendarMeta[calendarId]?.color,
                        isHoliday = calendarMeta[calendarId]?.isHoliday ?: false
                    )
                )
            }
        }
        return result
    }

    companion object {
        /**
         * 공휴일 캘린더 판별: 표시 이름/계정/내부 이름에 공휴일·휴일·holiday가 들어간 경우.
         * 예) "대한민국의 휴일", "공휴일", "Holidays in South Korea",
         *     "ko.south_korea#holiday@group.v.calendar.google.com"
         */
        fun isHolidayCalendar(displayName: String, accountName: String, calendarName: String): Boolean {
            val haystack = "$displayName $accountName $calendarName".lowercase()
            return "공휴일" in haystack ||
                "대한민국의 휴일" in haystack ||
                "holiday" in haystack ||
                "holidays" in haystack
        }

        /** 한 번의 동기화로 올릴 수 있는 일정 수 상한(과도한 쓰기 방지) */
        private const val MAX_EVENTS = 10_000

        fun hasPermission(context: Context): Boolean {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_CALENDAR
            ) == PackageManager.PERMISSION_GRANTED
        }
    }
}
