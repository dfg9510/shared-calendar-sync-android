package com.woojin.sharedcalendar.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.woojin.sharedcalendar.data.DeviceCalendar
import com.woojin.sharedcalendar.data.SharedEvent
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 앱의 유일한 화면 흐름.
 *  1) 로그인 / 회원가입 (AuthScreen)
 *  2) 그룹 만들기 / 초대코드로 참여 (GroupSetupScreen)
 *  3) 내 캘린더 1개 선택 + 자동 동기화 스위치 + 지금 바로 동기화 + 그룹 나가기 (HomeScreen)
 *  4) 공유 캘린더 일정 목록 (멤버 이름 태그와 함께 날짜/시간순 카드)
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
        snackbarHost = { SnackbarHost(snackbarHostState) }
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
            text = "내 캘린더 중 하나만 골라 지인들과 함께 보고, 바뀌면 자동으로 공유해요.",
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
// 3) + 4) 메인 화면: 캘린더 선택, 동기화 제어, 공유 일정 목록
// -------------------------------------------------------------------------

@Composable
private fun HomeScreen(
    viewModel: MainViewModel,
    state: MainUiState,
    onRequestPermission: () -> Unit
) {
    var showLeaveDialog by remember { mutableStateOf(false) }
    var showStopSharingDialog by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val group = state.group

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(color = MaterialTheme.colorScheme.primaryContainer) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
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
                            text = "내 닉네임: ${state.nickname.ifBlank { "-" }} · 멤버 ${group?.members?.size ?: 0}명 · ${state.user?.email ?: ""}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(onClick = { viewModel.signOut() }) {
                        Text("로그아웃")
                    }
                }

                val inviteCode = group?.inviteCode.orEmpty()
                if (inviteCode.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("초대코드", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = inviteCode,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.width(12.dp))
                        OutlinedButton(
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
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                CalendarSelectionCard(
                    state = state,
                    viewModel = viewModel,
                    onRequestPermission = onRequestPermission
                )
            }
            item {
                SyncControlCard(
                    state = state,
                    viewModel = viewModel,
                    onStopSharingClick = { showStopSharingDialog = true },
                    onLeaveClick = { showLeaveDialog = true }
                )
            }
            item {
                Text(
                    text = "공유 캘린더 일정 (${state.events.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (state.events.isEmpty()) {
                item {
                    Text(
                        text = "아직 공유된 일정이 없습니다. 공유할 캘린더를 하나 고르고 '지금 바로 동기화'를 눌러 보세요.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(items = state.events, key = { it.docId }) { event ->
                    EventCard(
                        event = event,
                        memberNames = group?.memberNames ?: emptyMap()
                    )
                }
            }
        }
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
private fun CalendarSelectionCard(
    state: MainUiState,
    viewModel: MainViewModel,
    onRequestPermission: () -> Unit
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "1. 공유할 캘린더 선택",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "기기 캘린더 중 딱 하나만 골라 공유합니다. 제목과 시간만 공유되고 설명·장소·참석자는 읽지 않습니다.",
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
                        selected = calendar.id == state.selectedCalendarId,
                        onClick = { viewModel.selectCalendar(calendar) }
                    )
                }
                val selectedName = state.selectedCalendarName
                if (selectedName.isNotBlank() && state.selectedCalendarId != -1L) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "선택됨: $selectedName",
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
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp)
    ) {
        RadioButton(selected = selected, onClick = onClick)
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
private fun SyncControlCard(
    state: MainUiState,
    viewModel: MainViewModel,
    onStopSharingClick: () -> Unit,
    onLeaveClick: () -> Unit
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "2. 자동 동기화",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(8.dp))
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
            Spacer(Modifier.height(8.dp))
            Text(
                text = "마지막 동기화: ${formatLastSync(state.lastSyncAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { viewModel.syncNow() },
                enabled = !state.busy && state.selectedCalendarId != -1L && state.hasCalendarPermission,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (state.busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text("지금 바로 동기화")
                }
            }
            Spacer(Modifier.height(8.dp))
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

@Composable
private fun EventCard(event: SharedEvent, memberNames: Map<String, String>) {
    val displayName = memberNames[event.ownerUid]?.takeIf { it.isNotBlank() }
        ?: event.ownerName.ifBlank { "멤버" }
    val tagColor = memberColor(event.ownerUid)

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatEventTime(event),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    color = tagColor.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = displayName,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = tagColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = event.title,
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

// -------------------------------------------------------------------------
// 날짜/시간/색상 표시 도우미
// -------------------------------------------------------------------------

private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN)
private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.KOREAN)
private val LAST_SYNC_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일 HH:mm", Locale.KOREAN)

private fun calendarColor(argb: Int): Color = Color(argb or 0xFF000000.toInt())

private fun memberColor(uid: String): Color {
    val hue = ((uid.hashCode().toLong() and 0xFFFFFFFFL) % 360L).toFloat()
    return Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.50f)))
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
            "${start.toLocalDate().format(DATE_FORMAT)} ${start.format(TIME_FORMAT)} ~ ${end.format(TIME_FORMAT)}"
        } else {
            "${start.toLocalDate().format(DATE_FORMAT)} ${start.format(TIME_FORMAT)} ~ " +
                "${end.toLocalDate().format(DATE_FORMAT)} ${end.format(TIME_FORMAT)}"
        }
    }
}
