package com.kkubunge.jangbibyeong.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.kkubunge.jangbibyeong.App

class MainActivity : ComponentActivity() {

    private val app: App
        get() = application as App

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            JangBiByeongApp(
                repository = app.repository,
                updater = app.updater,
            )
        }
    }

    override fun onResume() {
        super.onResume()
        // 사용자가 '출처를 알 수 없는 앱 설치' 권한을 허용하고 돌아오면 즉시 설치 창을 띄운다.
        app.updater.resumePendingInstallIfPermitted()
    }
}
