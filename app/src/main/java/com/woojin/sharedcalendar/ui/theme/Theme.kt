package com.woojin.sharedcalendar.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// 네이버 캘린더를 참고한 깔끔한 흰 배경 + 초록 포인트
private val LightColors = lightColorScheme(
    primary = Color(0xFF03C75A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3F6EC),
    onPrimaryContainer = Color(0xFF0B3D22),
    secondary = Color(0xFF5F6368),
    onSecondary = Color.White,
    background = Color.White,
    onBackground = Color(0xFF1F1F1F),
    surface = Color.White,
    onSurface = Color(0xFF1F1F1F),
    onSurfaceVariant = Color(0xFF767676),
    outlineVariant = Color(0xFFE8E8E8)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF2BD97B),
    onPrimary = Color(0xFF06351B),
    primaryContainer = Color(0xFF0E4D2A),
    onPrimaryContainer = Color(0xFFC9F2DA),
    secondary = Color(0xFFB8BDC4),
    onSecondary = Color(0xFF20242A)
)

@Composable
fun SharedCalendarTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
