package com.woojin.sharedcalendar.ui

import android.Manifest
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.woojin.sharedcalendar.data.DayMemory
import com.woojin.sharedcalendar.data.DeviceCalendar
import com.woojin.sharedcalendar.data.SharedEvent
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 앱의 유일한 화면 흐름.
 *  1) 로그인 / 회원가입 (AuthScreen)
 *  2) 그룹 만들기 / 초대코드로 참여 (GroupSetupScreen)
 *  3) 메인 (HomeScreen): 월간 캘린더(여러 날 일정은 연속 바) + 범례/검색 + 동기화 상태
 *     - 날짜 상세는 날짜를 눌렀을 때만 아래에 나타납니다.
 *     - 공유할 캘린더 선택은 처음 한 번만 메인에 보이고, 저장하면 숨겨집니다.
 *  4) 설정 (SettingsScreen): 초대코드, 공유 캘린더 수정, 자동 동기화, 멤버별 색상, 공유 해제/그룹 나가기
 */
@Composable
fun MainScreen(viewModel: MainViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onCalendarPermissionResult(granted)
    }

    // 설정 앱에서 권한을 바꾸고 돌아온 경우 등을 위해 화면이 다시 보일 때마다 캘린더 목록을 갱신합니다.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshCalendars()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                state.authLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                state.user == null -> AuthScreen(viewModel = viewModel, state = state)
                state.groupId == null -> GroupSetupScreen(viewModel = viewModel, state = state)
                else -> HomeScreen(
                    viewModel = viewModel,
                    state = state,
                    onRequestPermission = { permissionLauncher.launch(Manifest.permission.READ_CALENDAR) }
                )
            }
        }
    }
}

// -------------------------------------------------------------------------
// 1) 로그인 / 회원가입
// -------------------------------------------------------------------------

@Composable
private fun AuthScreen(viewModel: MainViewModel, state: MainUiState) {
    var isSignUp by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var nickname by remember { mutableStateOf(state.nickname) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "공유 캘린더",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "내 캘린더를 골라 지인들과 함께 보고, 바뀌면 자동으로 공유해요.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(28.dp))

        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text("이메일") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("비밀번호 (6자 이상)") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth()
        )
        if (isSignUp) {
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = nickname,
                onValueChange = { nickname = it },
                label = { Text("닉네임 (친구에게 표시될 이름)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = {
                if (isSignUp) {
                    viewModel.signUp(email, password, nickname)
                } else {
                    viewModel.signIn(email, password)
                }
            },
            enabled = !state.busy,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        ) {
            if (state.busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Text(if (isSignUp) "회원가입" else "로그인")
            }
        }
        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = { isSignUp = !isSignUp },
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (isSignUp) "이미 계정이 있어요 · 로그인" else "계정이 없나요? 회원가입")
        }
    }
}

// -------------------------------------------------------------------------
// 2) 그룹 만들기 / 초대코드로 참여
// -------------------------------------------------------------------------

@Composable
private fun GroupSetupScreen(viewModel: MainViewModel, state: MainUiState) {
    var nickname by remember(state.nickname) { mutableStateOf(state.nickname) }
    var groupName by remember { mutableStateOf("") }
    var inviteCode by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp)
    ) {
        Text(
            text = "그룹 설정",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "로그인: ${state.user?.email ?: ""}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))

        OutlinedTextField(
            value = nickname,
            onValueChange = { nickname = it },
            label = { Text("닉네임 (친구에게 표시될 이름)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(20.dp))

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "새 그룹 만들기",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "그룹을 만들면 6자리 초대코드가 생깁니다. 친구에게 이 코드를 알려 주세요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it },
                    label = { Text("그룹 이름 (예: 우리 가족, 동창 모임)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { viewModel.createGroup(groupName, nickname) },
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("그룹 만들기")
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "초대코드로 참여하기",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "친구에게 받은 6자리 코드를 입력하세요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = inviteCode,
                    onValueChange = { value ->
                        inviteCode = value.filter { it.isLetterOrDigit() }
                            .uppercase(Locale.ROOT)
                            .take(6)
                    },
                    label = { Text("초대코드 6자리") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { viewModel.joinGroup(inviteCode, nickname) },
                    enabled = !state.busy && inviteCode.length == 6,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("참여하기")
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        TextButton(
            onClick = { viewModel.signOut() },
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text("로그아웃")
        }
    }
}

// -------------------------------------------------------------------------
// 3) 메인: 월간 캘린더 + 선택 날짜 일정
// -------------------------------------------------------------------------

@Composable
private fun HomeScreen(
    viewModel: MainViewModel,
    state: MainUiState,
    onRequestPermission: () -> Unit
) {
    var showSettings by remember { mutableStateOf(false) }
    var showLeaveDialog by remember { mutableStateOf(false) }
    var showStopSharingDialog by remember { mutableStateOf(false) }

    if (showSettings) {
        SettingsScreen(
            viewModel = viewModel,
            state = state,
            onRequestPermission = onRequestPermission,
            onBack = { showSettings = false },
            onStopSharingClick = { showStopSharingDialog = true },
            onLeaveClick = { showLeaveDialog = true }
        )
    } else {
        MonthHome(
            viewModel = viewModel,
            state = state,
            onRequestPermission = onRequestPermission,
            onOpenSettings = { showSettings = true }
        )
    }

    if (showLeaveDialog) {
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = { Text("그룹 나가기") },
            text = {
                Text("그룹에서 나가면 내가 공유한 일정이 서버에서 모두 삭제되고 자동 동기화가 꺼집니다. 계속할까요?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLeaveDialog = false
                        viewModel.leaveGroup()
                    }
                ) {
                    Text("나가기", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveDialog = false }) {
                    Text("취소")
                }
            }
        )
    }

    if (showStopSharingDialog) {
        AlertDialog(
            onDismissRequest = { showStopSharingDialog = false },
            title = { Text("공유 해제") },
            text = {
                Text("내가 올린 일정을 서버에서 모두 삭제하고 캘린더 선택을 해제합니다. 그룹에는 그대로 남아 있습니다. 계속할까요?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showStopSharingDialog = false
                        showSettings = false
                        viewModel.stopSharing()
                    }
                ) {
                    Text("공유 해제", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showStopSharingDialog = false }) {
                    Text("취소")
                }
            }
        )
    }
}

@Composable
private fun MonthHome(
    viewModel: MainViewModel,
    state: MainUiState,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val group = state.group
    val today = remember { LocalDate.now() }
    var displayedMonth by remember { mutableStateOf(YearMonth.from(today)) }
    var selectedDate by remember { mutableStateOf(today) }
    // 날짜 상세는 처음에는 숨겨 두고, 날짜를 눌렀을 때만 보여줍니다(같은 날짜를 다시 누르면 숨김).
    var showDayDetail by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    // 일정 검색 영역은 상단 돋보기 아이콘을 눌렀을 때만 노출합니다.
    var showSearch by remember { mutableStateOf(false) }
    // 추억 메모 편집 상태: editingMemory가 null이면 새 메모 추가입니다.
    var showMemoryEditor by remember { mutableStateOf(false) }
    var editingMemory by remember { mutableStateOf<DayMemory?>(null) }
    var pickedPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var removePickedPhoto by remember { mutableStateOf(false) }
    var deletingMemory by remember { mutableStateOf<DayMemory?>(null) }
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pickedPhotoUri = uri
            removePickedPhoto = false
        }
    }

    // 같은 일정이 겹쳐 들어와도 한 번만 보여줍니다(숨김 필터 전 기준).
    val uniqueEvents = remember(state.events) {
        state.events
            .distinctBy { it.docId }
            .distinctBy { listOf(it.ownerUid, it.calendarId, it.eventId, it.startMillis) }
    }
    // 범례에서 꺼 둔 멤버의 일정은 숨깁니다.
    val dedupedEvents = remember(uniqueEvents, state.hiddenMemberUids) {
        uniqueEvents.filter { it.ownerUid !in state.hiddenMemberUids }
    }
    // 공휴일 캘린더 일정은 일정 목록/바/검색/상세에 넣지 않고 날짜 칸 음영으로만 표시합니다.
    val visibleEvents = remember(dedupedEvents) { dedupedEvents.filter { !it.isHoliday } }
    // 공휴일 음영은 멤버를 숨겨도 그룹 전체에 유지되도록 숨김 필터 전 목록에서 만듭니다.
    val holidayNamesByDate = remember(uniqueEvents) {
        val map = mutableMapOf<LocalDate, MutableSet<String>>()
        for (event in uniqueEvents.filter { it.isHoliday }) {
            for (date in eventDates(event)) {
                map.getOrPut(date) { mutableSetOf() }.add(event.title)
            }
        }
        map.mapValues { it.value.toList() }
    }
    val eventsByDate = remember(visibleEvents) {
        val map = mutableMapOf<LocalDate, MutableList<SharedEvent>>()
        for (event in visibleEvents) {
            for (date in eventDates(event)) {
                map.getOrPut(date) { mutableListOf() }.add(event)
            }
        }
        map
    }
    val memoriesByDate = remember(state.memories) {
        state.memories.groupBy { memory ->
            runCatching { LocalDate.parse(memory.date) }.getOrNull()
        }.filterKeys { it != null }.mapKeys { it.key!! }
    }
    val selectedMemories = memoriesByDate[selectedDate].orEmpty()
        .sortedBy { it.createdAtMillis }
    val selectedEvents = eventsByDate[selectedDate].orEmpty()
        .sortedWith(compareBy({ !it.allDay }, { it.startMillis }, { it.title }))
    val searchResults = remember(visibleEvents, searchQuery) {
        val query = searchQuery.trim()
        if (query.isEmpty()) {
            emptyList()
        } else {
            visibleEvents
                .filter { it.title.contains(query, ignoreCase = true) }
                .sortedWith(compareBy({ it.startMillis }, { it.title }))
                .take(50)
        }
    }
    val memberUids = group?.members?.takeIf { it.isNotEmpty() }
        ?: state.events.map { it.ownerUid }.distinct()

    fun selectDate(date: LocalDate, forceOpenDetail: Boolean) {
        if (!forceOpenDetail && date == selectedDate && showDayDetail) {
            showDayDetail = false
        } else {
            selectedDate = date
            displayedMonth = YearMonth.from(date)
            showDayDetail = true
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // 상단 바 (초대코드는 설정으로 옮겼습니다)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = group?.name ?: "공유 캘린더",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "내 닉네임: ${state.nickname.ifBlank { "-" }} · 멤버 ${group?.members?.size ?: 0}명",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            // 돋보기 아이콘: 설정 아이콘 왼쪽에 같은 크기로 두고, 누르면 검색 영역을 켜고 끕니다.
            IconButton(
                onClick = {
                    showSearch = !showSearch
                    if (!showSearch) searchQuery = ""
                }
            ) {
                Icon(imageVector = Icons.Filled.Search, contentDescription = "검색")
            }
            IconButton(onClick = onOpenSettings) {
                Icon(imageVector = Icons.Filled.Settings, contentDescription = "설정")
            }
            TextButton(onClick = { viewModel.signOut() }) {
                Text("로그아웃")
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 캘린더 선택은 저장 전(최초 1회)에만 메인에 보여줍니다. 저장 후에는 설정에서 수정합니다.
            if (!state.calendarSelectionSaved) {
                item {
                    CalendarSelectionCard(
                        state = state,
                        viewModel = viewModel,
                        onRequestPermission = onRequestPermission
                    )
                }
            }

            // 동기화 상태만 메인에 보여줍니다. '지금 바로 동기화' 버튼은 설정 > 자동 동기화에 있습니다.
            item {
                SyncStatusLine(
                    state = state,
                    onRetryClick = { viewModel.syncNow() }
                )
            }

            // 멤버 범례: 눌러서 특정 멤버 일정만 켜고 끕니다.
            if (memberUids.isNotEmpty()) {
                item {
                    MemberLegend(
                        memberUids = memberUids,
                        memberNames = group?.memberNames ?: emptyMap(),
                        events = state.events,
                        memberColors = state.memberColors,
                        hiddenMemberUids = state.hiddenMemberUids,
                        onToggle = { uid -> viewModel.toggleMemberVisibility(uid) }
                    )
                }
            }

            // 일정 검색 (돋보기 아이콘을 눌렀을 때만 노출, 닫으면 검색어도 비웁니다)
            if (showSearch) {
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("일정 검색") },
                        placeholder = { Text("제목으로 찾기") },
                        singleLine = true,
                        leadingIcon = {
                            Icon(imageVector = Icons.Filled.Search, contentDescription = "검색")
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(imageVector = Icons.Filled.Close, contentDescription = "검색 지우기")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (showSearch && searchQuery.isNotBlank()) {
                item {
                    Text(
                        text = "검색 결과 ${searchResults.size}개",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (searchResults.isEmpty()) {
                    item {
                        Text(
                            text = "찾는 일정이 없어요.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(items = searchResults, key = { "search-${it.docId}" }) { event ->
                        DayEventRow(
                            event = event,
                            memberNames = group?.memberNames ?: emptyMap(),
                            memberColors = state.memberColors,
                            showDate = true,
                            onClick = {
                                searchQuery = ""
                                showSearch = false
                                selectDate(eventStartDate(event), forceOpenDetail = true)
                            }
                        )
                    }
                }
            } else {
                item {
                    MonthCalendar(
                        displayedMonth = displayedMonth,
                        selectedDate = selectedDate,
                        today = today,
                        events = visibleEvents,
                        eventsByDate = eventsByDate,
                        holidayDates = holidayNamesByDate.keys,
                        memoryDates = memoriesByDate.keys,
                        memberColors = state.memberColors,
                        onMonthChange = { displayedMonth = it },
                        onDateSelect = { date -> selectDate(date, forceOpenDetail = false) },
                        onMoreClick = { date -> selectDate(date, forceOpenDetail = true) },
                        onTodayClick = {
                            selectedDate = today
                            displayedMonth = YearMonth.from(today)
                            showDayDetail = false
                        }
                    )
                }

                // 날짜 상세: 날짜를 눌렀을 때만 노출합니다.
                if (showDayDetail) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = selectedDate.format(FULL_DATE_FORMAT),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(top = 4.dp)
                            )
                            TextButton(onClick = { showDayDetail = false }) {
                                Text("닫기")
                            }
                        }
                    }
                    val selectedHolidayNames = holidayNamesByDate[selectedDate]
                    if (selectedHolidayNames != null) {
                        item {
                            Text(
                                text = "공휴일 · ${selectedHolidayNames.joinToString(", ")}",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = SUNDAY_RED
                            )
                        }
                    }
                    if (selectedEvents.isEmpty()) {
                        // 공휴일만 있는 날짜는 위의 공휴일 표시로 충분하므로 빈 일정 문구를 숨깁니다.
                        if (selectedHolidayNames == null) {
                            item {
                                Text(
                                    text = "이 날은 공유된 일정이 없어요.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        items(items = selectedEvents, key = { it.docId }) { event ->
                            DayEventRow(
                                event = event,
                                memberNames = group?.memberNames ?: emptyMap(),
                                memberColors = state.memberColors
                            )
                        }
                    }

                    // 추억 앨범: 이 날짜의 사진·메모
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "추억",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    editingMemory = null
                                    pickedPhotoUri = null
                                    removePickedPhoto = false
                                    showMemoryEditor = true
                                },
                                enabled = !state.busy
                            ) {
                                Text("메모 추가")
                            }
                        }
                    }
                    if (selectedMemories.isEmpty()) {
                        item {
                            Text(
                                text = "사진이나 짧은 메모를 남겨 추억 앨범처럼 모아 보세요.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        items(items = selectedMemories, key = { "memory-${it.docId}" }) { memory ->
                            MemoryCard(
                                memory = memory,
                                memberNames = group?.memberNames ?: emptyMap(),
                                isMine = memory.authorUid == state.user?.uid,
                                busy = state.busy,
                                onEditClick = {
                                    editingMemory = memory
                                    pickedPhotoUri = null
                                    removePickedPhoto = false
                                    showMemoryEditor = true
                                },
                                onDeleteClick = { deletingMemory = memory }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showMemoryEditor) {
        MemoryEditorDialog(
            date = selectedDate,
            editingMemory = editingMemory,
            pickedPhotoUri = pickedPhotoUri,
            removePhoto = removePickedPhoto,
            busy = state.busy,
            onPickPhoto = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onRemovePhoto = {
                pickedPhotoUri = null
                removePickedPhoto = true
            },
            onDismiss = { showMemoryEditor = false },
            onSave = { text ->
                val editing = editingMemory
                if (editing == null) {
                    viewModel.addMemory(selectedDate, text, pickedPhotoUri)
                } else {
                    viewModel.updateMemory(editing, text, pickedPhotoUri, removePickedPhoto)
                }
                showMemoryEditor = false
            }
        )
    }

    deletingMemory?.let { memory ->
        AlertDialog(
            onDismissRequest = { deletingMemory = null },
            title = { Text("추억 메모 삭제") },
            text = { Text("이 메모와 사진을 삭제할까요? 되돌릴 수 없습니다.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        deletingMemory = null
                        viewModel.deleteMemory(memory)
                    }
                ) {
                    Text("삭제", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingMemory = null }) {
                    Text("취소")
                }
            }
        )
    }
}

/** 마지막 동기화 시각과 성공/실패 상태. 실패하면 이유와 재시도 버튼을 보여줍니다. */
@Composable
private fun SyncStatusLine(state: MainUiState, onRetryClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val statusText = when (state.lastSyncSuccess) {
            true -> "마지막 동기화: ${formatLastSync(state.lastSyncAt)} · 성공"
            false -> "마지막 동기화: ${formatLastSync(state.lastSyncAt)} · 실패" +
                if (state.lastSyncError.isNotBlank()) " (${state.lastSyncError})" else ""
            null -> "아직 동기화한 적이 없어요."
        }
        Text(
            text = statusText,
            style = MaterialTheme.typography.bodySmall,
            color = when (state.lastSyncSuccess) {
                true -> MaterialTheme.colorScheme.primary
                false -> MaterialTheme.colorScheme.error
                null -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.weight(1f)
        )
        if (state.lastSyncSuccess == false) {
            TextButton(onClick = onRetryClick, enabled = !state.busy) {
                Text("재시도")
            }
        }
    }
}

/** 설정 > 자동 동기화 영역의 즉시 동기화 버튼. 동기화 중에는 진행 표시를 보여줍니다. */
@Composable
private fun SyncNowButton(state: MainUiState, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = !state.busy && state.calendarSelectionSaved && state.hasCalendarPermission,
        modifier = Modifier.fillMaxWidth()
    ) {
        if (state.busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary
            )
        } else {
            Text("지금 바로 동기화", style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** 멤버별 색상 범례. 칩을 누르면 그 멤버 일정을 켜고 끕니다. */
@Composable
private fun MemberLegend(
    memberUids: List<String>,
    memberNames: Map<String, String>,
    events: List<SharedEvent>,
    memberColors: Map<String, Int>,
    hiddenMemberUids: Set<String>,
    onToggle: (String) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
    ) {
        memberUids.forEach { uid ->
            val name = memberNames[uid]?.takeIf { it.isNotBlank() }
                ?: events.firstOrNull { it.ownerUid == uid }?.ownerName?.ifBlank { null }
                ?: "멤버"
            val hidden = uid in hiddenMemberUids
            val color = memberColor(uid, memberColors, events)
            Surface(
                shape = RoundedCornerShape(50),
                color = if (hidden) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    color.copy(alpha = 0.15f)
                },
                modifier = Modifier
                    .alpha(if (hidden) 0.55f else 1f)
                    .clickable { onToggle(uid) }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(color)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (hidden) "$name 숨김" else name,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (hidden) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            color
                        }
                    )
                }
            }
        }
    }
}

// -------------------------------------------------------------------------
// 월간 캘린더 (네이버 캘린더 참고: 흰 배경, 일요일 빨강/토요일 파랑, 오늘 초록 표시)
// 여러 날 일정은 날짜 셀을 가로지르는 연속 바(bar)로 표시합니다.
// -------------------------------------------------------------------------

@Composable
private fun MonthCalendar(
    displayedMonth: YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    events: List<SharedEvent>,
    eventsByDate: Map<LocalDate, List<SharedEvent>>,
    holidayDates: Set<LocalDate>,
    memoryDates: Set<LocalDate>,
    memberColors: Map<String, Int>,
    onMonthChange: (YearMonth) -> Unit,
    onDateSelect: (LocalDate) -> Unit,
    onMoreClick: (LocalDate) -> Unit,
    onTodayClick: () -> Unit
) {
    val firstDay = displayedMonth.atDay(1)
    // 일요일 시작: DayOfWeek.value는 월=1 ... 일=7
    val leadingBlanks = firstDay.dayOfWeek.value % 7
    val gridStart = firstDay.minusDays(leadingBlanks.toLong())
    val weekCount = (leadingBlanks + displayedMonth.lengthOfMonth() + 6) / 7
    val weekdayLabels = listOf("일", "월", "화", "수", "목", "금", "토")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            // 좌우 스와이프로 월 이동
            .pointerInput(displayedMonth) {
                var totalDrag = 0f
                detectHorizontalDragGestures(
                    onDragStart = { totalDrag = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        totalDrag += dragAmount
                        change.consume()
                    },
                    onDragEnd = {
                        when {
                            totalDrag > 80f -> onMonthChange(displayedMonth.minusMonths(1))
                            totalDrag < -80f -> onMonthChange(displayedMonth.plusMonths(1))
                        }
                        totalDrag = 0f
                    },
                    onDragCancel = { totalDrag = 0f }
                )
            }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onMonthChange(displayedMonth.minusMonths(1)) }) {
                Icon(imageVector = Icons.Filled.ChevronLeft, contentDescription = "이전 달")
            }
            Text(
                text = "${displayedMonth.year}년 ${displayedMonth.monthValue}월",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onTodayClick) {
                Text("오늘")
            }
            IconButton(onClick = { onMonthChange(displayedMonth.plusMonths(1)) }) {
                Icon(imageVector = Icons.Filled.ChevronRight, contentDescription = "다음 달")
            }
        }

        Row(modifier = Modifier.fillMaxWidth()) {
            weekdayLabels.forEachIndexed { index, label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    color = when (index) {
                        0 -> SUNDAY_RED
                        6 -> SATURDAY_BLUE
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 6.dp)
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        for (week in 0 until weekCount) {
            WeekRow(
                weekStart = gridStart.plusDays((week * 7).toLong()),
                displayedMonth = displayedMonth,
                selectedDate = selectedDate,
                today = today,
                events = events,
                eventsByDate = eventsByDate,
                holidayDates = holidayDates,
                memoryDates = memoryDates,
                memberColors = memberColors,
                onDateSelect = onDateSelect,
                onMoreClick = onMoreClick
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

/** 한 주에 걸쳐 이어지는 여러 날 일정의 구간(주 단위로 잘린 조각) */
private data class MultiDaySegment(
    val event: SharedEvent,
    val startCol: Int,
    val endCol: Int,
    val isEventStart: Boolean,
    val isEventEnd: Boolean,
    val lane: Int
)

@Composable
private fun WeekRow(
    weekStart: LocalDate,
    displayedMonth: YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    events: List<SharedEvent>,
    eventsByDate: Map<LocalDate, List<SharedEvent>>,
    holidayDates: Set<LocalDate>,
    memoryDates: Set<LocalDate>,
    memberColors: Map<String, Int>,
    onDateSelect: (LocalDate) -> Unit,
    onMoreClick: (LocalDate) -> Unit
) {
    val weekDates = (0 until 7).map { weekStart.plusDays(it.toLong()) }
    val weekEnd = weekDates.last()

    // 여러 날 일정을 연속 바로 그리기 위해 주 단위 구간으로 자르고 레인(줄)을 배정합니다.
    val multiEvents = events
        .filter { event ->
            val (start, end) = eventDateRange(event)
            end.isAfter(start) && !end.isBefore(weekStart) && !start.isAfter(weekEnd)
        }
        .sortedWith(
            compareBy<SharedEvent> { eventStartDate(it) }
                .thenByDescending { eventDates(it).size }
                .thenBy { it.title }
        )
    val laneEndCols = mutableListOf<Int>()
    val shownSegments = mutableListOf<MultiDaySegment>()
    val hiddenMultiCountByDate = mutableMapOf<LocalDate, Int>()
    for (event in multiEvents) {
        val (eventStart, eventEnd) = eventDateRange(event)
        val startCol = maxOf(0, (eventStart.toEpochDay() - weekStart.toEpochDay()).toInt())
        val endCol = minOf(6, (eventEnd.toEpochDay() - weekStart.toEpochDay()).toInt())
        var lane = laneEndCols.indexOfFirst { it < startCol }
        if (lane == -1 && laneEndCols.size < 2) {
            laneEndCols.add(endCol)
            lane = laneEndCols.lastIndex
        }
        if (lane == -1) {
            // 레인이 다 차면 '+n개'로 셉니다.
            for (col in startCol..endCol) {
                val date = weekDates[col]
                hiddenMultiCountByDate[date] = (hiddenMultiCountByDate[date] ?: 0) + 1
            }
        } else {
            laneEndCols[lane] = endCol
            shownSegments.add(
                MultiDaySegment(
                    event = event,
                    startCol = startCol,
                    endCol = endCol,
                    isEventStart = eventStart == weekDates[startCol],
                    isEventEnd = eventEnd == weekDates[endCol],
                    lane = lane
                )
            )
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        // 날짜 숫자 줄
        Row(modifier = Modifier.fillMaxWidth()) {
            weekDates.forEach { date ->
                val inDisplayedMonth = YearMonth.from(date) == displayedMonth
                val isToday = date == today
                val isHoliday = date in holidayDates
                val dateColor = when {
                    !inDisplayedMonth ->
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                    isHoliday || date.dayOfWeek == DayOfWeek.SUNDAY -> SUNDAY_RED
                    date.dayOfWeek == DayOfWeek.SATURDAY -> SATURDAY_BLUE
                    else -> MaterialTheme.colorScheme.onSurface
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .background(
                            when {
                                date == selectedDate -> MaterialTheme.colorScheme.primaryContainer
                                isHoliday -> HOLIDAY_SHADE
                                else -> Color.Transparent
                            }
                        )
                        .clickable { onDateSelect(date) }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(
                                if (isToday) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    Color.Transparent
                                }
                            )
                    ) {
                        Text(
                            text = date.dayOfMonth.toString(),
                            fontSize = 13.sp,
                            fontWeight = if (isToday || date == selectedDate) {
                                FontWeight.Bold
                            } else {
                                FontWeight.Normal
                            },
                            color = if (isToday) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                dateColor
                            }
                        )
                    }
                    // 추억 메모/사진이 있는 날짜 표시
                    if (date in memoryDates) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 1.dp)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(MEMORY_DOT_COLOR)
                        )
                    }
                }
            }
        }

        // 일정 영역: 위쪽 2줄은 여러 날 연속 바, 아래는 하루 일정 칩 + '+n개'
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(78.dp)
        ) {
            val cellWidth = maxWidth / 7

            // 선택 날짜 배경 + 빈 영역 클릭
            Row(modifier = Modifier.fillMaxSize()) {
                weekDates.forEach { date ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(
                                when {
                                    date == selectedDate -> MaterialTheme.colorScheme.primaryContainer
                                    date in holidayDates -> HOLIDAY_SHADE
                                    else -> Color.Transparent
                                }
                            )
                            .clickable { onDateSelect(date) }
                    )
                }
            }

            // 여러 날 일정 연속 바
            shownSegments.forEach { segment ->
                val span = segment.endCol - segment.startCol + 1
                val startInset = if (segment.isEventStart) 2.dp else 0.dp
                val endInset = if (segment.isEventEnd) 2.dp else 0.dp
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .offset(
                            x = cellWidth * segment.startCol + startInset,
                            y = (segment.lane * 16).dp
                        )
                        .width(cellWidth * span - startInset - endInset)
                        .height(14.dp)
                        .clip(
                            RoundedCornerShape(
                                topStart = if (segment.isEventStart) 3.dp else 0.dp,
                                bottomStart = if (segment.isEventStart) 3.dp else 0.dp,
                                topEnd = if (segment.isEventEnd) 3.dp else 0.dp,
                                bottomEnd = if (segment.isEventEnd) 3.dp else 0.dp
                            )
                        )
                        .background(eventColor(segment.event, memberColors))
                        .clickable { onDateSelect(weekDates[segment.startCol]) }
                        .padding(horizontal = 4.dp)
                ) {
                    if (segment.isEventStart || segment.startCol == 0) {
                        Text(
                            text = segment.event.title,
                            fontSize = 9.sp,
                            lineHeight = 11.sp,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 하루 일정 칩과 '+n개'(누르면 그날 전체 목록이 열립니다)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset(y = 34.dp)
            ) {
                weekDates.forEach { date ->
                    val singleEvents = eventsByDate[date].orEmpty()
                        .filter { event ->
                            val (start, end) = eventDateRange(event)
                            !end.isAfter(start)
                        }
                        .sortedWith(compareBy({ !it.allDay }, { it.startMillis }, { it.title }))
                    val shownSingle = singleEvents.take(2)
                    val overflowCount = (singleEvents.size - shownSingle.size) +
                        (hiddenMultiCountByDate[date] ?: 0)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 2.dp)
                    ) {
                        shownSingle.forEach { event ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(14.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(eventColor(event, memberColors))
                                    .clickable { onDateSelect(date) }
                                    .padding(horizontal = 3.dp)
                            ) {
                                Text(
                                    text = event.title,
                                    fontSize = 9.sp,
                                    lineHeight = 11.sp,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                        }
                        if (overflowCount > 0) {
                            Text(
                                text = "+${overflowCount}개",
                                fontSize = 9.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(3.dp))
                                    .clickable { onMoreClick(date) }
                                    .padding(horizontal = 3.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayEventRow(
    event: SharedEvent,
    memberNames: Map<String, String>,
    memberColors: Map<String, Int>,
    showDate: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val displayName = memberNames[event.ownerUid]?.takeIf { it.isNotBlank() }
        ?: event.ownerName.ifBlank { "멤버" }
    val color = eventColor(event, memberColors)
    val timeText = if (showDate) {
        "${eventStartDate(event).format(DATE_FORMAT)} · ${formatEventTime(event)}"
    } else {
        formatEventTime(event)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onClick)
                } else {
                    Modifier
                }
            )
            .padding(vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(38.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(color)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = event.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = timeText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(8.dp))
        Surface(
            color = color.copy(alpha = 0.15f),
            shape = RoundedCornerShape(50)
        ) {
            Text(
                text = displayName,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium,
                color = color,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

// -------------------------------------------------------------------------
// 4) 설정: 공유 캘린더 수정 / 자동 동기화 / 멤버별 색상 / 공유 해제·나가기
// -------------------------------------------------------------------------

@Composable
private fun SettingsScreen(
    viewModel: MainViewModel,
    state: MainUiState,
    onRequestPermission: () -> Unit,
    onBack: () -> Unit,
    onStopSharingClick: () -> Unit,
    onLeaveClick: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(imageVector = Icons.Filled.ArrowBack, contentDescription = "뒤로")
            }
            Text(
                text = "설정",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // 초대코드는 메인에서 설정으로 옮겼습니다.
            item {
                Column {
                    SettingsSectionTitle("초대코드")
                    val inviteCode = state.group?.inviteCode.orEmpty()
                    if (inviteCode.isEmpty()) {
                        Text(
                            text = "초대코드를 불러오는 중입니다.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = inviteCode,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(inviteCode))
                                    viewModel.postMessage("초대코드 $inviteCode 를 복사했습니다.")
                                }
                            ) {
                                Text("복사")
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "친구에게 이 코드를 알려 주면 같은 그룹에 참여할 수 있어요.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                CalendarSelectionCard(
                    state = state,
                    viewModel = viewModel,
                    onRequestPermission = onRequestPermission
                )
            }

            item {
                Column {
                    SettingsSectionTitle("자동 동기화")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("자동 동기화", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "캘린더가 바뀌면 바로, 안 되면 15분마다 백업 동기화",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = state.autoSyncEnabled,
                            onCheckedChange = { viewModel.setAutoSync(it) }
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    SyncStatusLine(
                        state = state,
                        onRetryClick = { viewModel.syncNow() }
                    )
                    Spacer(Modifier.height(8.dp))
                    SyncNowButton(
                        state = state,
                        onClick = { viewModel.syncNow() }
                    )
                }
            }

            item {
                MemberColorSection(state = state, viewModel = viewModel)
            }

            item {
                Column {
                    SettingsSectionTitle("그룹")
                    OutlinedButton(
                        onClick = onStopSharingClick,
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("공유 해제 (내 일정 삭제)")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onLeaveClick,
                        enabled = !state.busy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("그룹 나가기 (내 일정 삭제)", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

/**
 * 공유할 캘린더 다중 선택 + 저장.
 * 메인에서는 저장 전까지만, 설정에서는 언제든 수정할 수 있게 같은 카드를 씁니다.
 */
@Composable
private fun CalendarSelectionCard(
    state: MainUiState,
    viewModel: MainViewModel,
    onRequestPermission: () -> Unit
) {
    var draftIds by remember(state.selectedCalendarIds) {
        mutableStateOf(state.selectedCalendarIds)
    }

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "공유할 캘린더 선택",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "기기 캘린더를 여러 개 골라 공유할 수 있어요. 제목과 시간만 공유되고 설명·장소·참석자는 읽지 않습니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))

            if (!state.hasCalendarPermission) {
                Text(
                    text = "캘린더를 읽으려면 권한이 필요합니다.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = onRequestPermission) {
                    Text("캘린더 읽기 권한 허용")
                }
            } else if (state.calendars.isEmpty()) {
                Text(
                    text = "기기에 표시되는 캘린더가 없습니다. 캘린더 앱에 일정을 추가한 뒤 다시 열어 주세요.",
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                state.calendars.forEach { calendar ->
                    CalendarRow(
                        calendar = calendar,
                        checked = calendar.id in draftIds,
                        onCheckedChange = { checked ->
                            draftIds = if (checked) {
                                draftIds + calendar.id
                            } else {
                                draftIds - calendar.id
                            }
                        }
                    )
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { viewModel.saveCalendarSelection(draftIds) },
                    enabled = !state.busy &&
                        (!state.calendarSelectionSaved || draftIds != state.selectedCalendarIds),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (draftIds.isEmpty()) {
                            "선택 없이 저장 (공유 안 함)"
                        } else {
                            "저장 (${draftIds.size}개 공유)"
                        }
                    )
                }
                if (state.calendarSelectionSaved) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "현재 ${state.selectedCalendarIds.size}개 캘린더를 공유 중입니다.",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarRow(
    calendar: DeviceCalendar,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp)
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(calendarColor(calendar.color ?: DEFAULT_CALENDAR_COLOR_ARGB))
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = calendar.displayName,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (calendar.isHoliday) {
                Text(
                    text = "공휴일 캘린더 · 일정이 아닌 날짜 칸 음영으로 표시됩니다",
                    style = MaterialTheme.typography.bodySmall,
                    color = SUNDAY_RED
                )
            }
            if (calendar.accountName.isNotBlank()) {
                Text(
                    text = calendar.accountName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun MemberColorSection(state: MainUiState, viewModel: MainViewModel) {
    val group = state.group
    val memberUids = group?.members?.takeIf { it.isNotEmpty() }
        ?: state.events.map { it.ownerUid }.distinct()

    Column {
        SettingsSectionTitle("멤버별 색상")
        Text(
            text = "고르지 않으면 각 캘린더의 기본 색상을 쓰고, 그것도 없으면 기본 지정 색상을 씁니다. 고른 색상은 이 기기에만 저장됩니다.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))

        if (memberUids.isEmpty()) {
            Text(
                text = "아직 멤버 정보가 없습니다.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            memberUids.forEach { uid ->
                val name = group?.memberNames?.get(uid)?.takeIf { it.isNotBlank() }
                    ?: state.events.firstOrNull { it.ownerUid == uid }?.ownerName?.ifBlank { null }
                    ?: "멤버"
                val currentArgb = state.memberColors[uid]
                    ?: state.events.firstOrNull { it.ownerUid == uid && it.calendarColor != null && !it.isHoliday }?.calendarColor
                    ?: defaultMemberColorArgb(uid)

                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(Color(currentArgb))
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MEMBER_COLOR_PALETTE.forEach { argb ->
                            val selected = argb == currentArgb
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        width = if (selected) 2.dp else 0.dp,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            Color.Transparent
                                        },
                                        shape = CircleShape
                                    )
                                    .clickable { viewModel.setMemberColor(uid, argb) }
                            ) {
                                if (selected) {
                                    Text(
                                        text = "✓",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// -------------------------------------------------------------------------
// 날짜/시간/색상 표시 도우미
// -------------------------------------------------------------------------

private val SUNDAY_RED = Color(0xFFE03131)

/** 공휴일 날짜 칸 빨간색 음영(다크모드에서도 자연스럽도록 반투명 처리) */
private val HOLIDAY_SHADE = SUNDAY_RED.copy(alpha = 0.14f)

/** 추억 메모/사진이 있는 날짜 점 표시 색상 */
private val MEMORY_DOT_COLOR = Color(0xFFF08C00)

/** 캘린더 기본 색상이 없을 때 쓰는 기본 지정 색상(ARGB) */
private const val DEFAULT_CALENDAR_COLOR_ARGB: Int = 0xFF03C75A.toInt()
private val SATURDAY_BLUE = Color(0xFF1971C2)

private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN)
private val FULL_DATE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy년 M월 d일 (E)", Locale.KOREAN)
private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.KOREAN)
private val LAST_SYNC_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일 HH:mm", Locale.KOREAN)

/** 설정에서 고를 수 있는 멤버 색상 팔레트(ARGB) */
private val MEMBER_COLOR_PALETTE: List<Int> = listOf(
    0xFF03C75A.toInt(), // 초록
    0xFF1E6FD9.toInt(), // 파랑
    0xFFE03131.toInt(), // 빨강
    0xFFF08C00.toInt(), // 주황
    0xFF7048E8.toInt(), // 보라
    0xFFE64980.toInt(), // 분홍
    0xFF0CA678.toInt(), // 청록
    0xFF5F3DC4.toInt()  // 남보라
)

private fun calendarColor(argb: Int): Color = Color(argb or 0xFF000000.toInt())

/** 색상을 고르지 않은 멤버는 uid 해시로 팔레트에서 고정 색상을 정합니다. */
private fun defaultMemberColorArgb(uid: String): Int {
    val index = ((uid.hashCode().toLong() and 0xFFFFFFFFL) % MEMBER_COLOR_PALETTE.size).toInt()
    return MEMBER_COLOR_PALETTE[index]
}

/**
 * 멤버 표시 색상 우선순위:
 * 1) 설정에서 사용자가 고른 색상
 * 2) 그 멤버 일정의 캘린더 기본 색상
 * 3) 기본 지정 색상(uid 해시 팔레트)
 */
private fun memberColor(
    uid: String,
    chosenColors: Map<String, Int>,
    events: List<SharedEvent> = emptyList()
): Color {
    val argb = chosenColors[uid]
        ?: events.firstOrNull { it.ownerUid == uid && it.calendarColor != null && !it.isHoliday }?.calendarColor
        ?: defaultMemberColorArgb(uid)
    return calendarColor(argb)
}

/** 일정 표시 색상: 사용자 지정 멤버 색상 > 캘린더 기본 색상 > 기본 지정 색상 */
private fun eventColor(event: SharedEvent, chosenColors: Map<String, Int>): Color {
    val argb = chosenColors[event.ownerUid]
        ?: event.calendarColor
        ?: defaultMemberColorArgb(event.ownerUid)
    return calendarColor(argb)
}

/** 일정의 시작일과 마지막 날(종일 일정은 UTC 자정 기준, 종료일은 제외) */
private fun eventDateRange(event: SharedEvent): Pair<LocalDate, LocalDate> {
    return if (event.allDay) {
        val startDate = Instant.ofEpochMilli(event.startMillis).atZone(ZoneOffset.UTC).toLocalDate()
        val lastMillis = (event.endMillis - 1L).coerceAtLeast(event.startMillis)
        val lastDate = Instant.ofEpochMilli(lastMillis).atZone(ZoneOffset.UTC).toLocalDate()
        startDate to maxOf(startDate, lastDate)
    } else {
        val zone = ZoneId.systemDefault()
        val startDate = Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalDate()
        val lastMillis = if (event.endMillis > event.startMillis) {
            event.endMillis - 1L
        } else {
            event.startMillis
        }
        val lastDate = Instant.ofEpochMilli(lastMillis).atZone(zone).toLocalDate()
        startDate to maxOf(startDate, lastDate)
    }
}

private fun eventStartDate(event: SharedEvent): LocalDate = eventDateRange(event).first

/** 일정이 걸쳐 있는 날짜들 */
private fun eventDates(event: SharedEvent): List<LocalDate> {
    val (startDate, lastDate) = eventDateRange(event)
    if (!lastDate.isAfter(startDate)) return listOf(startDate)
    val dates = mutableListOf<LocalDate>()
    var date = startDate
    // 비정상적으로 긴 일정이 그리드를 무겁게 하지 않도록 상한을 둡니다.
    while (!date.isAfter(lastDate) && dates.size < 366) {
        dates.add(date)
        date = date.plusDays(1)
    }
    return dates
}

private fun formatLastSync(millis: Long): String {
    if (millis <= 0L) return "아직 없음"
    return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(LAST_SYNC_FORMAT)
}

private fun formatEventTime(event: SharedEvent): String {
    return if (event.allDay) {
        // 종일 일정의 시각은 UTC 자정 기준으로 저장됩니다.
        val startDate = Instant.ofEpochMilli(event.startMillis).atZone(ZoneOffset.UTC).toLocalDate()
        val lastMillis = (event.endMillis - 1L).coerceAtLeast(event.startMillis)
        val lastDate = Instant.ofEpochMilli(lastMillis).atZone(ZoneOffset.UTC).toLocalDate()
        if (lastDate.isAfter(startDate)) {
            "${startDate.format(DATE_FORMAT)} ~ ${lastDate.format(DATE_FORMAT)} · 종일"
        } else {
            "${startDate.format(DATE_FORMAT)} · 종일"
        }
    } else {
        val zone = ZoneId.systemDefault()
        val start = Instant.ofEpochMilli(event.startMillis).atZone(zone)
        val end = Instant.ofEpochMilli(event.endMillis).atZone(zone)
        if (start.toLocalDate() == end.toLocalDate()) {
            "${start.format(TIME_FORMAT)} ~ ${end.format(TIME_FORMAT)}"
        } else {
            "${start.toLocalDate().format(DATE_FORMAT)} ${start.format(TIME_FORMAT)} ~ " +
                "${end.toLocalDate().format(DATE_FORMAT)} ${end.format(TIME_FORMAT)}"
        }
    }
}


// -------------------------------------------------------------------------
// 추억 메모/사진 (날짜별 앨범)
// -------------------------------------------------------------------------

/** 날짜 상세에 보이는 추억 메모 한 건. 내 메모만 수정/삭제할 수 있습니다. */
@Composable
private fun MemoryCard(
    memory: DayMemory,
    memberNames: Map<String, String>,
    isMine: Boolean,
    busy: Boolean,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val authorName = memberNames[memory.authorUid]?.takeIf { it.isNotBlank() }
        ?: memory.authorName.ifBlank { "멤버" }
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            if (memory.photoBase64.isNotEmpty()) {
                val bitmap = remember(memory.docId, memory.photoBase64) {
                    decodeBase64Bitmap(memory.photoBase64)
                }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "추억 사진",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
            if (memory.text.isNotBlank()) {
                Text(
                    text = memory.text,
                    style = MaterialTheme.typography.bodyLarge
                )
                Spacer(Modifier.height(4.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = authorName +
                        if (memory.createdAtMillis > 0L) {
                            " · ${formatLastSync(memory.createdAtMillis)}"
                        } else {
                            ""
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (isMine) {
                    TextButton(onClick = onEditClick, enabled = !busy) {
                        Text("수정")
                    }
                    TextButton(onClick = onDeleteClick, enabled = !busy) {
                        Text("삭제", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

/** 메모 추가/수정 다이얼로그. 사진은 Photo Picker로 고르고, 저장 시 압축됩니다. */
@Composable
private fun MemoryEditorDialog(
    date: LocalDate,
    editingMemory: DayMemory?,
    pickedPhotoUri: Uri?,
    removePhoto: Boolean,
    busy: Boolean,
    onPickPhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var text by remember(editingMemory?.docId) { mutableStateOf(editingMemory?.text ?: "") }
    val context = LocalContext.current
    val pickedBitmap by produceState<Bitmap?>(initialValue = null, pickedPhotoUri) {
        value = if (pickedPhotoUri == null) {
            null
        } else {
            withContext(Dispatchers.IO) { decodeUriBitmap(context, pickedPhotoUri, 720) }
        }
    }
    val existingBitmap = remember(editingMemory?.docId, editingMemory?.photoBase64) {
        editingMemory?.photoBase64?.takeIf { it.isNotEmpty() }?.let { decodeBase64Bitmap(it) }
    }
    val previewBitmap = pickedBitmap ?: if (removePhoto) null else existingBitmap
    val hasPhoto = pickedPhotoUri != null ||
        (editingMemory?.photoBase64?.isNotEmpty() == true && !removePhoto)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (editingMemory == null) {
                    "${date.format(DATE_FORMAT)} 추억 남기기"
                } else {
                    "추억 메모 수정"
                }
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= 500) text = it },
                    label = { Text("짧은 메모") },
                    placeholder = { Text("예: 니지모리에서 기모노 입고 사진 찍은 날") },
                    minLines = 2,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
                if (previewBitmap != null) {
                    Image(
                        bitmap = previewBitmap.asImageBitmap(),
                        contentDescription = "선택한 사진",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onPickPhoto, enabled = !busy) {
                        Text(if (hasPhoto) "사진 바꾸기" else "사진 고르기")
                    }
                    if (hasPhoto) {
                        TextButton(onClick = onRemovePhoto, enabled = !busy) {
                            Text("사진 빼기")
                        }
                    }
                }
                Text(
                    text = "사진은 긴 변 1280px 이하로 줄여 압축해서 공유됩니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(text) },
                enabled = !busy && (text.isNotBlank() || hasPhoto)
            ) {
                Text("저장")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text("취소")
            }
        }
    )
}

private fun decodeBase64Bitmap(base64: String): Bitmap? {
    return try {
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    } catch (_: Exception) {
        null
    }
}

/** 미리보기용으로 Uri 사진을 축소해 디코딩합니다. */
private fun decodeUriBitmap(
    context: android.content.Context,
    uri: Uri,
    maxDimension: Int
): Bitmap? {
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        var sampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sampleSize * 2) >= maxDimension) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        }
    } catch (_: Exception) {
        null
    }
}
