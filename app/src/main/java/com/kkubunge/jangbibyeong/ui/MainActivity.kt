package com.kkubunge.jangbibyeong.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.kkubunge.jangbibyeong.App
import com.kkubunge.jangbibyeong.util.PhotoStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SharedPhotoBatch(
    val id: Long,
    val photoPaths: List<String>,
    val failedCount: Int = 0,
)

class MainActivity : ComponentActivity() {

    private val app: App
        get() = application as App

    private val _sharedPhotos = MutableStateFlow<SharedPhotoBatch?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShareIntent(intent)
        setContent {
            JangBiByeongApp(
                repository = app.repository,
                updater = app.updater,
                sharedPhotosFlow = _sharedPhotos.asStateFlow(),
                onConsumeSharedPhotos = { _sharedPhotos.value = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // 사용자가 '출처를 알 수 없는 앱 설치' 권한을 허용하고 돌아오면 즉시 설치 창을 띄운다.
        app.updater.resumePendingInstallIfPermitted()
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent == null) return
        if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return

        val action = intent.action ?: return
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return

        val uris = extractSharedImageUris(intent)
        if (uris.isEmpty()) return

        // 동일 인텐트 중복 처리 방지
        intent.action = null

        lifecycleScope.launch {
            val savedPaths = mutableListOf<String>()
            var failedCount = 0
            for (uri in uris) {
                val saved = PhotoStorage.importPhotoFromUri(this@MainActivity, uri)
                if (saved != null) {
                    savedPaths += saved
                } else {
                    failedCount++
                }
            }
            if (savedPaths.isNotEmpty() || failedCount > 0) {
                _sharedPhotos.value = SharedPhotoBatch(
                    id = System.nanoTime(),
                    photoPaths = savedPaths,
                    failedCount = failedCount,
                )
            }
        }
    }

    private fun extractSharedImageUris(intent: Intent): List<Uri> {
        val collected = LinkedHashSet<Uri>()
        when (intent.action) {
            Intent.ACTION_SEND -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?.let { collected += it }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?.forEach { collected += it }
            }
        }

        val clip = intent.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.uri?.let { collected += it }
            }
        }
        return collected.toList()
    }
}
