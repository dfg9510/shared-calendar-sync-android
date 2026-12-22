package com.woojin.sharedcalendar.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.woojin.sharedcalendar.data.AppPreferences
import com.woojin.sharedcalendar.data.DayMemory
import com.woojin.sharedcalendar.data.CalendarReader
import com.woojin.sharedcalendar.data.DeviceCalendar
import com.woojin.sharedcalendar.data.GroupData
import com.woojin.sharedcalendar.data.GroupRepository
import com.woojin.sharedcalendar.data.SharedEvent
import com.woojin.sharedcalendar.sync.CalendarSyncWorker
import com.woojin.sharedcalendar.sync.SyncScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlin.math.max

/** 화면 전체가 구독하는 UI 상태 */
data class MainUiState(
    val authLoading: Boolean = true,
    val user: FirebaseUser? = null,
    val groupId: String? = null,
    val group: GroupData? = null,
    val events: List<SharedEvent> = emptyList(),
    val memories: List<DayMemory> = emptyList(),
    val calendars: List<DeviceCalendar> = emptyList(),
    val hasCalendarPermission: Boolean = false,
    val selectedCalendarIds: Set<Long> = emptySet(),
    val calendarSelectionSaved: Boolean = false,
    val memberColors: Map<String, Int> = emptyMap(),
    val hiddenMemberUids: Set<String> = emptySet(),
    val autoSyncEnabled: Boolean = true,
    val lastSyncAt: Long = 0L,
    val lastSyncSuccess: Boolean? = null,
    val lastSyncError: String = "",
    val nickname: String = "",
    val busy: Boolean = false,
    val message: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext: Context = application.applicationContext
    private val prefs = AppPreferences(appContext)
    private val repo = GroupRepository()
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()

    private val _uiState = MutableStateFlow(
        MainUiState(
            selectedCalendarIds = prefs.selectedCalendarIds,
            calendarSelectionSaved = prefs.calendarSelectionSaved,
            memberColors = prefs.memberColors,
            hiddenMemberUids = prefs.hiddenMemberUids,
            autoSyncEnabled = prefs.autoSyncEnabled,
            lastSyncAt = prefs.lastSyncAt,
            lastSyncSuccess = prefs.lastSyncSuccess,
            lastSyncError = prefs.lastSyncError,
            nickname = prefs.nickname
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var groupRegistration: ListenerRegistration? = null
    private var eventsRegistration: ListenerRegistration? = null
    private var memoriesRegistration: ListenerRegistration? = null
    private var attachedGroupId: String? = null

    private val authStateListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val user = firebaseAuth.currentUser
        if (user == null) {
            attachedGroupId = null
            detachListeners()
            _uiState.update {
                it.copy(
                    authLoading = false,
                    user = null,
                    groupId = null,
                    group = null,
                    events = emptyList(),
                    memories = emptyList()
                )
            }
        } else {
            // 다른 계정으로 로그인했다면 이전 계정의 그룹 선택을 지웁니다.
            if (prefs.accountUid.isNotEmpty() && prefs.accountUid != user.uid) {
                prefs.selectedGroupId = ""
                prefs.lastSyncAt = 0L
                prefs.lastSyncSuccess = null
                prefs.lastSyncError = ""
            }
            prefs.accountUid = user.uid
            if (prefs.nickname.isEmpty()) {
                prefs.nickname = user.displayName ?: ""
            }
            val groupId = prefs.selectedGroupId.ifEmpty { null }
            _uiState.update {
                it.copy(
                    authLoading = false,
                    user = user,
                    groupId = if (groupId != null) groupId else it.groupId,
                    nickname = prefs.nickname,
                    selectedCalendarIds = prefs.selectedCalendarIds,
                    calendarSelectionSaved = prefs.calendarSelectionSaved,
                    memberColors = prefs.memberColors,
                    hiddenMemberUids = prefs.hiddenMemberUids,
                    autoSyncEnabled = prefs.autoSyncEnabled,
                    lastSyncAt = prefs.lastSyncAt,
                    lastSyncSuccess = prefs.lastSyncSuccess,
                    lastSyncError = prefs.lastSyncError
                )
            }
            if (groupId != null) {
                attachGroupListeners(groupId)
                updateAutoSync()
            }
        }
    }

    init {
        auth.addAuthStateListener(authStateListener)
        refreshCalendars()
    }

    // ---------------------------------------------------------------------
    // 캘린더 목록 / 권한
    // ---------------------------------------------------------------------

    fun refreshCalendars() {
        val granted = CalendarReader.hasPermission(appContext)
        val calendars: List<DeviceCalendar> = if (granted) {
            try {
                CalendarReader(appContext).getCalendars()
            } catch (e: Exception) {
                _uiState.update { it.copy(message = "캘린더 목록을 읽지 못했습니다: ${e.localizedMessage}") }
                emptyList()
            }
        } else {
            emptyList()
        }

        // 기기에서 사라진 캘린더는 선택에서 제외합니다.
        var selectedIds = prefs.selectedCalendarIds
        if (granted && calendars.isNotEmpty()) {
            val availableIds = calendars.map { it.id }.toSet()
            val pruned = selectedIds.intersect(availableIds)
            if (pruned != selectedIds) {
                selectedIds = pruned
                prefs.selectedCalendarIds = pruned
            }
        }

        _uiState.update {
            it.copy(
                hasCalendarPermission = granted,
                calendars = calendars,
                selectedCalendarIds = selectedIds,
                calendarSelectionSaved = prefs.calendarSelectionSaved,
                memberColors = prefs.memberColors,
                hiddenMemberUids = prefs.hiddenMemberUids,
                lastSyncAt = prefs.lastSyncAt,
                lastSyncSuccess = prefs.lastSyncSuccess,
                lastSyncError = prefs.lastSyncError,
                autoSyncEnabled = prefs.autoSyncEnabled
            )
        }
        updateAutoSync()
    }

    fun onCalendarPermissionResult(granted: Boolean) {
        refreshCalendars()
        if (!granted) {
            _uiState.update { it.copy(message = "캘린더를 공유하려면 '캘린더 읽기' 권한이 필요합니다.") }
            return
        }
        updateAutoSync()
        val state = _uiState.value
        if (state.groupId != null && state.calendarSelectionSaved) {
            syncNow(silent = true)
        }
    }

    // ---------------------------------------------------------------------
    // 로그인 / 회원가입 / 로그아웃
    // ---------------------------------------------------------------------

    fun signIn(email: String, password: String) {
        if (email.isBlank() || password.isBlank()) {
            postMessage("이메일과 비밀번호를 입력해 주세요.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            try {
                withContext(Dispatchers.IO) { repo.signIn(email, password) }
                _uiState.update { it.copy(busy = false) }
            } catch (e: Exception) {
                _uiState.update { it.copy(busy = false, message = friendlyMessage(e, "로그인에 실패했습니다.")) }
            }
        }
    }

    fun signUp(email: String, password: String, nickname: String) {
        if (email.isBlank()) {
            postMessage("이메일을 입력해 주세요.")
            return
        }
        if (password.length < 6) {
            postMessage("비밀번호는 6자 이상으로 정해 주세요.")
            return
        }
        if (nickname.isBlank()) {
            postMessage("친구에게 표시될 닉네임을 입력해 주세요.")
            return
        }
        if (nickname.trim().length > MAX_NICKNAME_LENGTH) {
            postMessage("닉네임은 ${MAX_NICKNAME_LENGTH}자 이내로 입력해 주세요.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            try {
                val cleanNickname = nickname.trim()
                withContext(Dispatchers.IO) { repo.signUp(email, password, cleanNickname) }
                prefs.nickname = cleanNickname
                _uiState.update { it.copy(busy = false, nickname = cleanNickname) }
            } catch (e: Exception) {
                _uiState.update { it.copy(busy = false, message = friendlyMessage(e, "회원가입에 실패했습니다.")) }
            }
        }
    }

    fun signOut() {
        SyncScheduler.disableAutoSync(appContext)
        repo.signOut()
        _uiState.update { it.copy(message = null) }
    }

    // ---------------------------------------------------------------------
    // 그룹 생성 / 참여 / 나가기
    // ---------------------------------------------------------------------

    fun createGroup(groupName: String, nickname: String) {
        if (groupName.isBlank()) {
            postMessage("그룹 이름을 입력해 주세요.")
            return
        }
        if (nickname.isBlank()) {
            postMessage("닉네임을 입력해 주세요.")
            return
        }
        if (nickname.trim().length > MAX_NICKNAME_LENGTH) {
            postMessage("닉네임은 ${MAX_NICKNAME_LENGTH}자 이내로 입력해 주세요.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            try {
                val cleanNickname = nickname.trim()
                val group = withContext(Dispatchers.IO) { repo.createGroup(groupName, cleanNickname) }
                onGroupEntered(
                    group = group,
                    nickname = cleanNickname,
                    message = "그룹이 만들어졌습니다. 초대코드(${group.inviteCode})를 친구에게 알려 주세요."
                )
            } catch (e: Exception) {
                _uiState.update { it.copy(busy = false, message = friendlyMessage(e, "그룹 생성에 실패했습니다.")) }
            }
        }
    }

    fun joinGroup(code: String, nickname: String) {
        if (code.trim().length != 6) {
            postMessage("6자리 초대코드를 입력해 주세요.")
            return
        }
        if (nickname.isBlank()) {
            postMessage("닉네임을 입력해 주세요.")
            return
        }
        if (nickname.trim().length > MAX_NICKNAME_LENGTH) {
            postMessage("닉네임은 ${MAX_NICKNAME_LENGTH}자 이내로 입력해 주세요.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            try {
                val cleanNickname = nickname.trim()
                val group = withContext(Dispatchers.IO) { repo.joinGroup(code, cleanNickname) }
                onGroupEntered(
                    group = group,
                    nickname = cleanNickname,
                    message = "'${group.name}' 그룹에 참여했습니다."
                )
            } catch (e: Exception) {
                _uiState.update { it.copy(busy = false, message = friendlyMessage(e, "그룹 참여에 실패했습니다.")) }
            }
        }
    }

    private fun onGroupEntered(group: GroupData, nickname: String, message: String) {
        prefs.nickname = nickname
        prefs.selectedGroupId = group.id
        _uiState.update {
            it.copy(
                busy = false,
                groupId = group.id,
                group = group,
                nickname = nickname,
                message = message
            )
        }
        attachGroupListeners(group.id)
        updateAutoSync()
        val state = _uiState.value
        if (state.calendarSelectionSaved && CalendarReader.hasPermission(appContext)) {
            syncNow(silent = true)
        }
    }

    /** 공유 해제: 그룹에는 남되 내가 올린 일정만 서버에서 지우고 캘린더 선택을 해제합니다. */
    fun stopSharing() {
        val state = _uiState.value
        val groupId = state.groupId ?: return
        val uid = repo.currentUid ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            SyncScheduler.disableAutoSync(appContext)
            try {
                withContext(Dispatchers.IO) { repo.deleteMyEvents(groupId, uid) }
                prefs.clearCalendarSelection()
                _uiState.update {
                    it.copy(
                        busy = false,
                        selectedCalendarIds = emptySet(),
                        calendarSelectionSaved = false,
                        message = "공유를 해제했고 내가 올린 일정을 서버에서 모두 삭제했습니다."
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(busy = false, message = friendlyMessage(e, "공유 해제에 실패했습니다.")) }
                updateAutoSync()
            }
        }
    }

    fun leaveGroup() {
        val groupId = _uiState.value.groupId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            SyncScheduler.disableAutoSync(appContext)
            // 나가는 도중 멤버 자격이 사라져 구독이 권한 오류를 내지 않도록 먼저 구독을 끊습니다.
            attachedGroupId = null
            detachListeners()
            try {
                withContext(Dispatchers.IO) { repo.leaveGroup(groupId) }
                prefs.selectedGroupId = ""
                _uiState.update {
                    it.copy(
                        busy = false,
                        groupId = null,
                        group = null,
                        events = emptyList(),
                        memories = emptyList(),
                        message = "그룹에서 나갔고 내가 올린 일정과 추억 메모를 모두 삭제했습니다."
                    )
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(busy = false, message = friendlyMessage(e, "그룹 나가기에 실패했습니다.")) }
                attachGroupListeners(groupId)
                updateAutoSync()
            }
        }
    }

    // ---------------------------------------------------------------------
    // 캘린더 선택 / 자동 동기화 / 즉시 동기화
    // ---------------------------------------------------------------------

    /**
     * 공유할 캘린더 선택(여러 개)을 저장합니다.
     * 저장하면 메인에서 선택 영역이 숨겨지고, 이후 수정은 설정에서 합니다.
     * 빈 선택으로 저장하면 내가 올린 일정이 동기화 때 서버에서 정리됩니다.
     */
    fun saveCalendarSelection(calendarIds: Set<Long>) {
        prefs.selectedCalendarIds = calendarIds
        prefs.calendarSelectionSaved = true
        _uiState.update {
            it.copy(
                selectedCalendarIds = calendarIds,
                calendarSelectionSaved = true,
                message = if (calendarIds.isEmpty()) {
                    "공유할 캘린더를 모두 해제했습니다. 내가 올린 일정을 정리합니다."
                } else {
                    "캘린더 ${calendarIds.size}개를 공유하도록 저장했습니다."
                }
            )
        }
        updateAutoSync()
        if (_uiState.value.groupId != null) {
            syncNow(silent = true)
        }
    }

    /** 멤버 표시 색상을 이 기기에 저장합니다(설정 > 멤버별 색상). */
    fun setMemberColor(uid: String, argb: Int) {
        prefs.setMemberColor(uid, argb)
        _uiState.update { it.copy(memberColors = prefs.memberColors) }
    }

    /** 범례에서 멤버 일정을 켜고 끕니다. 숨긴 멤버는 이 기기에만 저장됩니다. */
    fun toggleMemberVisibility(uid: String) {
        val hidden = uid !in prefs.hiddenMemberUids
        prefs.setMemberHidden(uid, hidden)
        _uiState.update { it.copy(hiddenMemberUids = prefs.hiddenMemberUids) }
    }

    fun setAutoSync(enabled: Boolean) {
        prefs.autoSyncEnabled = enabled
        _uiState.update {
            it.copy(
                autoSyncEnabled = enabled,
                message = if (enabled) {
                    "자동 동기화를 켰습니다. 캘린더가 바뀌면 자동으로 공유되고, 15분마다 백업 동기화합니다."
                } else {
                    "자동 동기화를 껐습니다. '지금 바로 동기화'로 직접 동기화할 수 있습니다."
                }
            )
        }
        updateAutoSync()
    }

    fun syncNow(silent: Boolean = false) {
        val state = _uiState.value
        if (state.groupId == null) {
            recordSyncFailure("먼저 그룹에 참여해 주세요.")
            return
        }
        if (!state.calendarSelectionSaved) {
            recordSyncFailure("공유할 캘린더를 먼저 선택해 저장해 주세요.")
            return
        }
        if (!CalendarReader.hasPermission(appContext)) {
            recordSyncFailure("캘린더 읽기 권한을 먼저 허용해 주세요.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            try {
                val outcome = withContext(Dispatchers.IO) { CalendarSyncWorker.performSync(appContext) }
                val msg = when {
                    outcome.skippedReason != null -> "동기화를 건너뛰었습니다: ${outcome.skippedReason}"
                    else -> "동기화 완료 (${outcome.uploaded}개 일정 반영, ${outcome.deleted}개 정리)"
                }
                // performSync가 이미 결과를 기록했으므로 저장된 상태를 그대로 반영합니다.
                _uiState.update {
                    it.copy(
                        busy = false,
                        lastSyncAt = prefs.lastSyncAt,
                        lastSyncSuccess = prefs.lastSyncSuccess,
                        lastSyncError = prefs.lastSyncError,
                        message = if (silent && outcome.skippedReason == null) it.message else msg
                    )
                }
            } catch (e: Exception) {
                val reason = friendlyMessage(e, "잠시 후 다시 시도해 주세요.")
                prefs.recordSyncResult(success = false, error = reason)
                _uiState.update {
                    it.copy(
                        busy = false,
                        lastSyncAt = prefs.lastSyncAt,
                        lastSyncSuccess = false,
                        lastSyncError = reason,
                        message = "동기화 실패: $reason"
                    )
                }
            }
        }
    }

    /** 동기화를 시작도 못 한 경우를 실패 상태로 기록하고 이유를 보여줍니다. */
    private fun recordSyncFailure(reason: String) {
        prefs.recordSyncResult(success = false, error = reason)
        _uiState.update {
            it.copy(
                lastSyncAt = prefs.lastSyncAt,
                lastSyncSuccess = false,
                lastSyncError = reason,
                message = reason
            )
        }
    }

    /** 현재 상태 기준으로 자동 동기화 예약을 켜거나 끕니다. */
    private fun updateAutoSync() {
        val state = _uiState.value
        // 로그인 전에는 예약 상태를 건드리지 않습니다. (로그아웃/그룹 나가기는 각자 명시적으로 취소)
        if (state.user == null) return
        val ready = state.user != null &&
            state.groupId != null &&
            state.calendarSelectionSaved &&
            state.selectedCalendarIds.isNotEmpty() &&
            state.autoSyncEnabled &&
            CalendarReader.hasPermission(appContext)
        if (ready) {
            SyncScheduler.enableAutoSync(appContext)
        } else {
            SyncScheduler.disableAutoSync(appContext)
        }
    }

    // ---------------------------------------------------------------------
    // 날짜별 추억 메모/사진
    // ---------------------------------------------------------------------

    /**
     * 선택한 날짜에 메모/사진을 추가합니다.
     * 사진(Uri)은 최대 1280px로 줄이고 JPEG로 압축해 base64로 저장합니다.
     */
    fun addMemory(date: LocalDate, text: String, photoUri: Uri?) {
        val groupId = _uiState.value.groupId ?: return
        if (text.isBlank() && photoUri == null) {
            postMessage("메모를 입력하거나 사진을 골라 주세요.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            try {
                val photoBase64 = photoUri?.let {
                    withContext(Dispatchers.IO) { compressPhotoToBase64(it) }
                }
                withContext(Dispatchers.IO) {
                    repo.addMemory(
                        groupId = groupId,
                        date = date.toString(),
                        text = text,
                        photoBase64 = photoBase64,
                        authorName = _uiState.value.nickname
                    )
                }
                _uiState.update { it.copy(busy = false, message = "추억 메모를 남겼습니다.") }
            } catch (e: Exception) {
                _uiState.update { it.copy(busy = false, message = friendlyMessage(e, "메모 저장에 실패했습니다.")) }
            }
        }
    }

    /** 내 메모 수정. photoUri가 있으면 사진 교체, removePhoto면 사진 제거, 둘 다 아니면 유지합니다. */
    fun updateMemory(memory: DayMemory, text: String, photoUri: Uri?, removePhoto: Boolean) {
        val groupId = _uiState.value.groupId ?: return
        val willHavePhoto = photoUri != null || (memory.photoBase64.isNotEmpty() && !removePhoto)
        if (text.isBlank() && !willHavePhoto) {
            postMessage("메모를 입력하거나 사진을 골라 주세요.")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            try {
                val photoBase64: String? = when {
                    photoUri != null -> withContext(Dispatchers.IO) { compressPhotoToBase64(photoUri) }
                    removePhoto -> ""
                    else -> null
                }
                withContext(Dispatchers.IO) {
                    repo.updateMemory(groupId, memory.docId, text, photoBase64)
                }
                _uiState.update { it.copy(busy = false, message = "추억 메모를 수정했습니다.") }
            } catch (e: Exception) {
                _uiState.update { it.copy(busy = false, message = friendlyMessage(e, "메모 수정에 실패했습니다.")) }
            }
        }
    }

    fun deleteMemory(memory: DayMemory) {
        val groupId = _uiState.value.groupId ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(busy = true) }
            try {
                withContext(Dispatchers.IO) { repo.deleteMemory(groupId, memory.docId) }
                _uiState.update { it.copy(busy = false, message = "추억 메모를 삭제했습니다.") }
            } catch (e: Exception) {
                _uiState.update { it.copy(busy = false, message = friendlyMessage(e, "메모 삭제에 실패했습니다.")) }
            }
        }
    }

    /**
     * 사진을 Firestore 문서(1MB)에 들어갈 크기로 압축합니다.
     * 긴 변 최대 1280px, JPEG 품질을 낮춰 가며 약 450KB 이하로 맞춥니다.
     */
    private fun compressPhotoToBase64(uri: Uri): String {
        val resolver = appContext.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: throw IllegalStateException("사진을 열 수 없습니다.")
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalStateException("사진 형식을 읽을 수 없습니다.")
        }
        var sampleSize = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sampleSize * 2) >= MAX_PHOTO_DIMENSION) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        var bitmap = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: throw IllegalStateException("사진을 열 수 없습니다.")

        // EXIF 방향 보정
        val orientation = try {
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees != 0f) {
            val matrix = Matrix().apply { postRotate(degrees) }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) bitmap.recycle()
            bitmap = rotated
        }

        // 긴 변 1280px로 축소
        val longest = max(bitmap.width, bitmap.height)
        if (longest > MAX_PHOTO_DIMENSION) {
            val scale = MAX_PHOTO_DIMENSION.toFloat() / longest
            val scaled = Bitmap.createScaledBitmap(
                bitmap,
                max(1, (bitmap.width * scale).toInt()),
                max(1, (bitmap.height * scale).toInt()),
                true
            )
            if (scaled !== bitmap) bitmap.recycle()
            bitmap = scaled
        }

        var quality = 82
        var bytes: ByteArray
        while (true) {
            val stream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, stream)
            bytes = stream.toByteArray()
            if (bytes.size <= MAX_PHOTO_BYTES || quality <= 40) break
            quality -= 14
        }
        // 품질만으로 부족하면 크기를 줄여 다시 압축합니다.
        while (bytes.size > MAX_PHOTO_BYTES && max(bitmap.width, bitmap.height) > 320) {
            val scaled = Bitmap.createScaledBitmap(
                bitmap,
                max(1, (bitmap.width * 0.8f).toInt()),
                max(1, (bitmap.height * 0.8f).toInt()),
                true
            )
            if (scaled !== bitmap) bitmap.recycle()
            bitmap = scaled
            val stream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 70, stream)
            bytes = stream.toByteArray()
        }
        bitmap.recycle()
        if (bytes.size > MAX_PHOTO_BYTES) {
            throw IllegalStateException("사진이 너무 커서 저장할 수 없습니다. 다른 사진을 골라 주세요.")
        }
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    // ---------------------------------------------------------------------
    // 실시간 구독
    // ---------------------------------------------------------------------

    private fun attachGroupListeners(groupId: String) {
        if (attachedGroupId == groupId && groupRegistration != null) return
        detachListeners()
        attachedGroupId = groupId
        groupRegistration = repo.listenGroup(
            groupId = groupId,
            onData = { group ->
                if (group == null) {
                    // 그룹 문서가 사라졌거나 접근할 수 없는 경우
                    attachedGroupId = null
                    detachListeners()
                    prefs.selectedGroupId = ""
                    SyncScheduler.disableAutoSync(appContext)
                    _uiState.update {
                        it.copy(
                            groupId = null,
                            group = null,
                            events = emptyList(),
                            memories = emptyList(),
                            message = "그룹 정보를 찾을 수 없습니다. 새 그룹을 만들거나 초대코드로 다시 참여해 주세요."
                        )
                    }
                } else {
                    _uiState.update { it.copy(group = group) }
                }
            },
            onError = { error ->
                _uiState.update { it.copy(message = "그룹 정보를 불러오지 못했습니다: $error") }
            }
        )
        eventsRegistration = repo.listenEvents(
            groupId = groupId,
            onData = { events ->
                _uiState.update { it.copy(events = events) }
            },
            onError = { error ->
                _uiState.update { it.copy(message = "공유 일정을 불러오지 못했습니다: $error") }
            }
        )
        memoriesRegistration = repo.listenMemories(
            groupId = groupId,
            onData = { memories ->
                _uiState.update { it.copy(memories = memories) }
            },
            onError = { error ->
                // 규칙 재게시 전이면 권한 오류가 날 수 있습니다. 일정 화면은 그대로 두고 안내만 합니다.
                _uiState.update { it.copy(message = "추억 메모를 불러오지 못했습니다. Firestore 규칙 재게시가 필요할 수 있습니다: $error") }
            }
        )
    }

    private fun detachListeners() {
        groupRegistration?.remove()
        eventsRegistration?.remove()
        memoriesRegistration?.remove()
        groupRegistration = null
        eventsRegistration = null
        memoriesRegistration = null
    }

    // ---------------------------------------------------------------------
    // 기타
    // ---------------------------------------------------------------------

    fun postMessage(message: String) {
        _uiState.update { it.copy(message = message) }
    }

    fun clearMessage() {
        _uiState.update { it.copy(message = null) }
    }

    private fun friendlyMessage(e: Throwable, fallback: String): String {
        return when (e) {
            is FirebaseAuthException -> when (e.errorCode) {
                "ERROR_INVALID_EMAIL" -> "이메일 형식이 올바르지 않습니다."
                "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL", "ERROR_INVALID_LOGIN_CREDENTIALS" ->
                    "이메일 또는 비밀번호가 올바르지 않습니다."
                "ERROR_EMAIL_ALREADY_IN_USE" -> "이미 가입된 이메일입니다. 로그인해 주세요."
                "ERROR_WEAK_PASSWORD" -> "비밀번호는 6자 이상이어야 합니다."
                "ERROR_USER_NOT_FOUND" -> "가입되지 않은 이메일입니다."
                "ERROR_TOO_MANY_REQUESTS" -> "시도가 너무 많습니다. 잠시 후 다시 시도해 주세요."
                "ERROR_NETWORK_REQUEST_FAILED" -> "네트워크 연결을 확인해 주세요."
                else -> e.localizedMessage ?: fallback
            }
            is FirebaseFirestoreException -> when (e.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    "권한이 없습니다. 로그인 상태와 Firestore 보안 규칙을 확인해 주세요."
                FirebaseFirestoreException.Code.UNAVAILABLE -> "네트워크에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요."
                else -> e.localizedMessage ?: fallback
            }
            else -> e.message?.takeIf { it.isNotBlank() } ?: fallback
        }
    }

    override fun onCleared() {
        auth.removeAuthStateListener(authStateListener)
        detachListeners()
        super.onCleared()
    }

    private companion object {
        const val MAX_NICKNAME_LENGTH = 20
        const val MAX_PHOTO_DIMENSION = 1280
        // base64로 약 600K자 이하가 되도록 바이너리 상한을 둡니다.
        const val MAX_PHOTO_BYTES = 450_000
    }
}
