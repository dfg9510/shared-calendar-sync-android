package com.woojin.sharedcalendar

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.woojin.sharedcalendar.ui.MainScreen
import com.woojin.sharedcalendar.ui.theme.SharedCalendarTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableFirestoreOfflineCache()
        setContent {
            SharedCalendarTheme {
                MainScreen()
            }
        }
    }

    /**
     * Firestore 오프라인 캐시를 명시적으로 켭니다.
     * 마지막으로 동기화된 그룹/일정이 기기에 캐시되어, 오프라인에서도 그대로 보입니다.
     * 설정은 Firestore를 처음 쓰기 전에 적용해야 하므로 화면을 그리기 전에 호출하고,
     * 이미 사용이 시작된 경우(예: 백그라운드 동기화가 먼저 실행)에는 기본 캐시 설정을 그대로 둡니다.
     */
    private fun enableFirestoreOfflineCache() {
        try {
            val settings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(
                    PersistentCacheSettings.newBuilder().build()
                )
                .build()
            FirebaseFirestore.getInstance().firestoreSettings = settings
        } catch (e: Exception) {
            Log.w(TAG, "Firestore offline cache settings not applied", e)
        }
    }

    private companion object {
        const val TAG = "MainActivity"
    }
}
