package com.woojin.sharedcalendar

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.woojin.sharedcalendar.ui.MainScreen
import com.woojin.sharedcalendar.ui.theme.SharedCalendarTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SharedCalendarTheme {
                MainScreen()
            }
        }
    }
}
