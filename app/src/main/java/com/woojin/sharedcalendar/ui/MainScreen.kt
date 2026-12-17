package com.woojin.sharedcalendar.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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

/**
 * 앱의 유일한 화면 흐름.
 *  1) 로그인 / 회원가입 (AuthScreen)
 *  2) 그룹 만들기 / 초대코드로 참여 (GroupSetupScreen)
 *  3) 메인 (HomeScreen): 월간 캘린더 + 선택한 날짜 일정 + 지금 바로 동기화
 *     - 공유할 캘린더 선택은 처음 한 번만 메인에 보이고, 저장하면 숨겨집니다.
 *  4) 설정 (SettingsScreen): 공유 캘린더 수정, 자동 동기화, 멤버별 색상, 공유 해제/그룹 나가기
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
    val clipboard = LocalClipboardManager.current
    val group = state.group
    val today = remember { LocalDate.now() }
    var displayedMonth by remember { mutableStateOf(YearMonth.from(today)) }
    var selectedDate by remember { mutableStateOf(today) }

    val eventsByDate = remember(state.events) {
        val map = mutableMapOf<LocalDate, MutableList<SharedEvent>>()
        for (event in state.events) {
            for (date in eventDates(event)) {
                map.getOrPut(date) { mutableListOf() }.add(event)
            }
        }
        map
    }
    val selectedEvents = eventsByDate[selectedDate].orEmpty()
        .sortedWith(compareBy({ !it.allDay }, { it.startMillis }))

    Column(modifier = Modifier.fillMaxSize()) {
        // 상단 바
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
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
                IconButton(onClick = onOpenSettings) {
                    Icon(imageVector = Icons.Filled.Settings, contentDescription = "설정")
                }
                TextButton(onClick = { viewModel.signOut() }) {
                    Text("로그아웃")
                }
            }
            val inviteCode = group?.inviteCode.orEmpty()
            if (inviteCode.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "초대코드 $inviteCode",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(inviteCode))
                            viewModel.postMessage("초대코드 $inviteCode 를 복사했습니다.")
                        }
                    ) {
                        Text("복사")
                    }
                }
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

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "마지막 동기화: ${formatLastSync(state.lastSyncAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { viewModel.syncNow() },
                        enabled = !state.busy && state.calendarSelectionSaved && state.hasCalendarPermission
                    ) {
                        if (state.busy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Text("지금 바로 동기화")
                        }
                    }
                }
            }

            item {
                MonthCalendar(
                    displayedMonth = displayedMonth,
                    selectedDate = selectedDate,
                    today = today,
                    eventsByDate = eventsByDate,
                    memberColors = state.memberColors,
                    onMonthChange = { displayedMonth = it },
                    onDateSelect = { date ->
                        selectedDate = date
                        displayedMonth = YearMonth.from(date)
                    },
                    onTodayClick = {
                        selectedDate = today
                        displayedMonth = YearMonth.from(today)
                    }
                )
            }

            item {
                Text(
                    text = selectedDate.format(FULL_DATE_FORMAT),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (selectedEvents.isEmpty()) {
                item {
                    Text(
                        text = "이 날은 공유된 일정이 없어요.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
        }
    }
}

// -------------------------------------------------------------------------
// 월간 캘린더 (네이버 캘린더 참고: 흰 배경, 일요일 빨강/토요일 파랑, 오늘 초록 표시)
// -------------------------------------------------------------------------

@Composable
private fun MonthCalendar(
    displayedMonth: YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    eventsByDate: Map<LocalDate, List<SharedEvent>>,
    memberColors: Map<String, Int>,
    onMonthChange: (YearMonth) -> Unit,
    onDateSelect: (LocalDate) -> Unit,
    onTodayClick: () -> Unit
) {
    val firstDay = displayedMonth.atDay(1)
    // 일요일 시작: DayOfWeek.value는 월=1 ... 일=7
    val leadingBlanks = firstDay.dayOfWeek.value % 7
    val gridStart = firstDay.minusDays(leadingBlanks.toLong())
    val weekCount = (leadingBlanks + displayedMonth.lengthOfMonth() + 6) / 7
    val weekdayLabels = listOf("일", "월", "화", "수", "목", "금", "토")

    Column(modifier = Modifier.fillMaxWidth()) {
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
            Row(modifier = Modifier.fillMaxWidth()) {
                for (dayIndex in 0 until 7) {
                    val date = gridStart.plusDays((week * 7 + dayIndex).toLong())
                    DayCell(
                        date = date,
                        inDisplayedMonth = YearMonth.from(date) == displayedMonth,
                        isToday = date == today,
                        isSelected = date == selectedDate,
                        events = eventsByDate[date].orEmpty(),
                        memberColors = memberColors,
                        onClick = { onDateSelect(date) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    inDisplayedMonth: Boolean,
    isToday: Boolean,
    isSelected: Boolean,
    events: List<SharedEvent>,
    memberColors: Map<String, Int>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dateColor = when {
        !inDisplayedMonth -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        date.dayOfWeek == DayOfWeek.SUNDAY -> SUNDAY_RED
        date.dayOfWeek == DayOfWeek.SATURDAY -> SATURDAY_BLUE
        else -> MaterialTheme.colorScheme.onSurface
    }

    Column(
        modifier = modifier
            .height(72.dp)
            .background(
                if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp, vertical = 3.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (isToday) MaterialTheme.colorScheme.primary else Color.Transparent)
                .align(Alignment.CenterHorizontally)
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                fontSize = 13.sp,
                fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal,
                color = if (isToday) MaterialTheme.colorScheme.onPrimary else dateColor
            )
        }
        Spacer(Modifier.height(2.dp))
        events.take(2).forEach { event ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(3.dp))
                    .background(memberColor(event.ownerUid, memberColors))
                    .padding(horizontal = 3.dp, vertical = 1.dp)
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
        if (events.size > 2) {
            Text(
                text = "+${events.size - 2}",
                fontSize = 9.sp,
                lineHeight = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 3.dp)
            )
        }
    }
}

@Composable
private fun DayEventRow(
    event: SharedEvent,
    memberNames: Map<String, String>,
    memberColors: Map<String, Int>
) {
    val displayName = memberNames[event.ownerUid]?.takeIf { it.isNotBlank() }
        ?: event.ownerName.ifBlank { "멤버" }
    val color = memberColor(event.ownerUid, memberColors)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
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
                text = formatEventTime(event),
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
                    Text(
                        text = "마지막 동기화: ${formatLastSync(state.lastSyncAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                .background(calendarColor(calendar.color))
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = calendar.displayName,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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
            text = "캘린더에 표시될 멤버 색상을 고르세요. 이 기기에만 저장됩니다.",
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

private fun memberColor(uid: String, chosenColors: Map<String, Int>): Color {
    return Color(chosenColors[uid] ?: defaultMemberColorArgb(uid))
}

/** 일정이 걸쳐 있는 날짜들(종일 일정은 UTC 자정 기준, 종료일은 제외) */
private fun eventDates(event: SharedEvent): List<LocalDate> {
    val startDate: LocalDate
    val lastDate: LocalDate
    if (event.allDay) {
        startDate = Instant.ofEpochMilli(event.startMillis).atZone(ZoneOffset.UTC).toLocalDate()
        val lastMillis = (event.endMillis - 1L).coerceAtLeast(event.startMillis)
        lastDate = Instant.ofEpochMilli(lastMillis).atZone(ZoneOffset.UTC).toLocalDate()
    } else {
        val zone = ZoneId.systemDefault()
        startDate = Instant.ofEpochMilli(event.startMillis).atZone(zone).toLocalDate()
        val lastMillis = if (event.endMillis > event.startMillis) {
            event.endMillis - 1L
        } else {
            event.startMillis
        }
        lastDate = Instant.ofEpochMilli(lastMillis).atZone(zone).toLocalDate()
    }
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
