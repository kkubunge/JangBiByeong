package com.kkubunge.jangbibyeong.ui.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.kkubunge.jangbibyeong.BuildConfig
import com.kkubunge.jangbibyeong.ai.AiDebugLogger
import com.kkubunge.jangbibyeong.ai.GearSpecSearchService
import com.kkubunge.jangbibyeong.model.AppSettings
import com.kkubunge.jangbibyeong.model.HobbyCategory
import com.kkubunge.jangbibyeong.model.ThemeMode
import com.kkubunge.jangbibyeong.ui.components.AiDebugLogDialog
import com.kkubunge.jangbibyeong.ui.components.copyTextToClipboard
import com.kkubunge.jangbibyeong.update.RemoteVersionInfo
import com.kkubunge.jangbibyeong.update.UpdateUiState
import com.kkubunge.jangbibyeong.util.DateMoneyUtils
import kotlinx.coroutines.launch
import java.io.InputStream
import java.io.OutputStream

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    categories: List<HobbyCategory>,
    gearsCount: Int,
    updateState: UpdateUiState,
    onCheckUpdate: () -> Unit,
    onStartUpdate: (RemoteVersionInfo) -> Unit,
    onRetryInstall: (RemoteVersionInfo, String) -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onBatchTranslateGearsToKorean: suspend () -> Result<Int>,
    onAddCategory: (name: String, emoji: String) -> Unit,
    onDeleteCategory: (String) -> Unit,
    onExportBackup: suspend (OutputStream) -> Result<Int>,
    onImportBackup: suspend (InputStream) -> Result<Int>,
    onLoadSampleData: () -> Unit,
    onClearAllData: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var newCategoryEmoji by remember { mutableStateOf("🏕️") }
    var newCategoryName by remember { mutableStateOf("") }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showUpdateCategory by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = showUpdateCategory) {
        showUpdateCategory = false
    }
    var showApiKey by remember { mutableStateOf(false) }
    var showAiDebugLogDialog by remember { mutableStateOf(false) }
    var isTestingApiKey by remember { mutableStateOf(false) }
    var isBatchTranslating by remember { mutableStateOf(false) }
    var apiTestResultMessage by remember { mutableStateOf<String?>(null) }
    var apiTestIsError by remember { mutableStateOf(false) }
    val aiLogs by AiDebugLogger.logs.collectAsState()
    val aiService = remember { GearSpecSearchService() }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val out = context.contentResolver.openOutputStream(uri)
                if (out != null) {
                    onExportBackup(out).fold(
                        onSuccess = { count ->
                            onShowMessage("장비 ${count}점과 사진 백업 파일을 저장했습니다.")
                        },
                        onFailure = { err ->
                            onShowMessage("백업 저장 실패: ${err.message}")
                        },
                    )
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val input = context.contentResolver.openInputStream(uri)
                if (input != null) {
                    onImportBackup(input).fold(
                        onSuccess = { count ->
                            onShowMessage("백업 파일에서 장비 ${count}점의 데이터를 복원했습니다.")
                        },
                        onFailure = { err ->
                            onShowMessage("백업 복원 실패: ${err.message}")
                        },
                    )
                }
            }
        }
    }

    if (showUpdateCategory) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(onClick = { showUpdateCategory = false }) {
                        Icon(imageVector = Icons.Default.ChevronLeft, contentDescription = "설정으로 돌아가기")
                    }
                    Text(
                        text = "업데이트",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }

            // 인앱 업데이트 센터 카드
            item {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.SystemUpdate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "원터치 인앱 업데이트",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "현재 설치 버전: v${BuildConfig.VERSION_NAME} (빌드 #${BuildConfig.VERSION_CODE} · ${BuildConfig.BUILD_ID})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Text(
                            text = "GitHub에서 새 빌드가 완료되면 브라우저에서 다시 내려받을 필요 없이 여기서 바로 업데이트할 수 있습니다. 고정 서명 키를 사용하므로 기존에 저장한 모든 장비 이력이 그대로 유지됩니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        when (updateState) {
                            is UpdateUiState.Idle -> {
                                Button(
                                    onClick = onCheckUpdate,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(imageVector = Icons.Default.Refresh, contentDescription = null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("최신 업데이트 확인")
                                }
                            }

                            is UpdateUiState.Checking -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Text("GitHub 최신 릴리스 확인 중...")
                                }
                            }

                            is UpdateUiState.UpToDate -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = "이미 최신 버전이 설치되어 있습니다. (${DateMoneyUtils.formatTimestamp(updateState.checkedAtMillis)} 확인)",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                OutlinedButton(
                                    onClick = onCheckUpdate,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("다시 확인")
                                }
                            }

                            is UpdateUiState.UpdateAvailable -> {
                                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = "새 버전 발견: v${updateState.info.versionName} (빌드 #${updateState.info.versionCode})",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        if (updateState.info.publishedAt.isNotBlank()) {
                                            Text(
                                                text = "빌드 시각: ${updateState.info.publishedAt}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        if (updateState.info.releaseNotes.isNotBlank()) {
                                            Text(
                                                text = updateState.info.releaseNotes,
                                                style = MaterialTheme.typography.bodySmall,
                                            )
                                        }
                                    }
                                }
                                Button(
                                    onClick = { onStartUpdate(updateState.info) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        if (updateState.info.apkSizeBytes > 0L) {
                                            "다운로드 및 바로 업데이트 (${DateMoneyUtils.formatBytes(updateState.info.apkSizeBytes)})"
                                        } else {
                                            "다운로드 및 바로 업데이트"
                                        },
                                    )
                                }
                            }

                            is UpdateUiState.Downloading -> {
                                val pct = (updateState.progressFraction * 100).toInt()
                                Text(
                                    text = "APK 다운로드 중... ($pct%)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                LinearProgressIndicator(
                                    progress = { updateState.progressFraction },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text(
                                    text = "${DateMoneyUtils.formatBytes(updateState.downloadedBytes)} / ${DateMoneyUtils.formatBytes(updateState.totalBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            is UpdateUiState.NeedsInstallPermission -> {
                                Text(
                                    text = "다운로드가 완료되었습니다. '출처를 알 수 없는 앱 설치' 권한을 허용한 뒤 아래 설치 버튼을 눌러주세요.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = onOpenPermissionSettings,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text("권한 설정 열기")
                                    }
                                    Button(
                                        onClick = {
                                            onRetryInstall(updateState.info, updateState.downloadedApkPath)
                                        },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text("설치 실행")
                                    }
                                }
                            }

                            is UpdateUiState.ReadyToInstall -> {
                                Button(
                                    onClick = {
                                        onRetryInstall(updateState.info, updateState.downloadedApkPath)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("내려받은 v${updateState.info.versionName} 설치 창 열기")
                                }
                            }

                            is UpdateUiState.Error -> {
                                Text(
                                    text = updateState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                OutlinedButton(
                                    onClick = onCheckUpdate,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text("다시 시도")
                                }
                            }
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "앱 시작 시 새 업데이트 자동 확인",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "새 빌드가 올라오면 장비함 상단에 원터치 업데이트 배너를 띄웁니다.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = settings.autoCheckUpdateOnLaunch,
                                onCheckedChange = { checked ->
                                    onUpdateSettings { it.copy(autoCheckUpdateOnLaunch = checked) }
                                },
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(64.dp)) }
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(
                text = "설정",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
            )
        }

        // Google Gemini AI 스펙 검색 설정
        item {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "🤖 Google Gemini AI 스펙 자동 검색",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "장비 등록 화면에서 장비 모델명만 입력하고 [Google AI로 기본 스펙 자동 채우기]를 누르면 인터넷 검색을 통해 브랜드, 세부 품목, 출시가, 상세 스펙(무게·규격·소재 등)을 자동으로 채워줍니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = settings.geminiApiKey,
                        onValueChange = { key ->
                            onUpdateSettings { it.copy(geminiApiKey = AiDebugLogger.sanitizeApiKey(key)) }
                        },
                        label = { Text("Google Gemini API Key") },
                        placeholder = { Text("AIza... 또는 AQ...") },
                        singleLine = true,
                        visualTransformation = if (showApiKey) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            TextButton(onClick = { showApiKey = !showApiKey }) {
                                Text(if (showApiKey) "숨김" else "보기")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = !isTestingApiKey,
                            onClick = {
                                isTestingApiKey = true
                                apiTestResultMessage = "Google 서버에 API 키 유효성 및 사용 가능 모델을 조회 중입니다..."
                                apiTestIsError = false
                                scope.launch {
                                    val res = aiService.runApiKeyDiagnostics(settings.geminiApiKey)
                                    isTestingApiKey = false
                                    res.fold(
                                        onSuccess = { msg ->
                                            apiTestIsError = false
                                            apiTestResultMessage = msg
                                        },
                                        onFailure = { err ->
                                            apiTestIsError = true
                                            apiTestResultMessage = err.message ?: "API 키 진단 실패"
                                        },
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            if (isTestingApiKey) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("진단 중...")
                            } else {
                                Text("⚡ API 키 연결 진단")
                            }
                        }

                        OutlinedButton(
                            onClick = { showAiDebugLogDialog = true },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("📜 디버그 로그 (${aiLogs.size})")
                        }
                    }

                    apiTestResultMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (apiTestIsError) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    if (aiLogs.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                copyTextToClipboard(
                                    context = context,
                                    label = "AI_Debug_Logs",
                                    text = AiDebugLogger.exportAllAsText(),
                                )
                            },
                        ) {
                            Text("📋 최근 AI 디버그 로그 전체 클립보드 복사")
                        }
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "장비명 · 브랜드 한글 우선 표시",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "AI 스펙 검색 및 사진 인식 시 브랜드와 제품명을 자연스러운 한글 표기로 가져옵니다.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.preferKoreanGearNames,
                            onCheckedChange = { checked ->
                                onUpdateSettings { it.copy(preferKoreanGearNames = checked) }
                            },
                        )
                    }

                    if (gearsCount > 0) {
                        OutlinedButton(
                            enabled = !isBatchTranslating,
                            onClick = {
                                isBatchTranslating = true
                                scope.launch {
                                    val res = onBatchTranslateGearsToKorean()
                                    isBatchTranslating = false
                                    res.fold(
                                        onSuccess = { count ->
                                            if (count > 0) {
                                                onShowMessage("영문 장비 ${count}점의 브랜드/장비명을 한글로 변환했습니다.")
                                            } else {
                                                onShowMessage("변환할 영문 장비명·브랜드가 없거나 이미 한글로 되어 있습니다.")
                                            }
                                        },
                                        onFailure = { err ->
                                            onShowMessage("일괄 한글 변환 실패: ${err.message}")
                                        },
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (isBatchTranslating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("등록된 영문 장비명·브랜드 한글 변환 중...")
                            } else {
                                Text("🇰🇷 기존 등록된 영문 장비명 · 브랜드 일괄 한글 변환")
                            }
                        }
                    }
                }
            }
        }

        // 화면 테마 설정
        item {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "🎨 화면 테마",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.themeMode == mode,
                                onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                                label = { Text(mode.label) },
                            )
                        }
                    }
                }
            }
        }

        // 데이터 백업 및 복원
        item {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "💾 장비 데이터 & 사진 통합 백업",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "모든 장비 정보, 이력 타임라인, 첨부된 원본 사진들을 하나의 ZIP 파일로 내보내거나 복원할 수 있습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                exportLauncher.launch("장비병_백업_${DateMoneyUtils.todayString()}.zip")
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(imageVector = Icons.Default.Upload, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("백업 내보내기")
                        }
                        OutlinedButton(
                            onClick = {
                                importLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(imageVector = Icons.Default.Download, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("백업 불러오기")
                        }
                    }
                }
            }
        }

        // 취미 카테고리 커스텀 관리
        item {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "🏷️ 취미 카테고리 관리",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = newCategoryEmoji,
                            onValueChange = { newCategoryEmoji = it },
                            label = { Text("이모지") },
                            singleLine = true,
                            modifier = Modifier.width(84.dp),
                        )
                        OutlinedTextField(
                            value = newCategoryName,
                            onValueChange = { newCategoryName = it },
                            label = { Text("새 취미 이름") },
                            placeholder = { Text("예: 프라모델, 드론") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = {
                                if (newCategoryName.isNotBlank()) {
                                    onAddCategory(newCategoryName, newCategoryEmoji)
                                    newCategoryName = ""
                                }
                            },
                        ) {
                            Icon(imageVector = Icons.Default.Add, contentDescription = "취미 추가")
                        }
                    }

                    categories.forEach { cat ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${cat.emoji} ${cat.name}",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            if (cat.id != "etc") {
                                IconButton(
                                    onClick = { onDeleteCategory(cat.id) },
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Delete,
                                        contentDescription = "삭제",
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 샘플 데이터 & 초기화
        item {
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "🧪 데이터 도구",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = {
                                onLoadSampleData()
                                onShowMessage("샘플 장비와 이력 데이터를 추가했습니다.")
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("샘플 데이터 추가")
                        }
                        OutlinedButton(
                            onClick = { showResetConfirm = true },
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("전체 초기화", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        // 업데이트 카테고리 진입 항목
        item {
            val statusBadge = when (updateState) {
                is UpdateUiState.UpdateAvailable -> "새 버전 v${updateState.info.versionName}"
                is UpdateUiState.Downloading -> "다운로드 ${(updateState.progressFraction * 100).toInt()}%"
                is UpdateUiState.NeedsInstallPermission -> "설치 권한 필요"
                is UpdateUiState.ReadyToInstall -> "설치 준비됨"
                is UpdateUiState.Checking -> "확인 중..."
                else -> "v${BuildConfig.VERSION_NAME}"
            }
            val highlightBadge = updateState is UpdateUiState.UpdateAvailable ||
                updateState is UpdateUiState.Downloading ||
                updateState is UpdateUiState.NeedsInstallPermission ||
                updateState is UpdateUiState.ReadyToInstall

            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showUpdateCategory = true },
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.SystemUpdate,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "업데이트",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "최신 버전 확인 · 원터치 인앱 업데이트",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Surface(
                        color = if (highlightBadge) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(
                            text = statusBadge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (highlightBadge) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = "열기",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(64.dp)) }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("모든 데이터를 초기화할까요?") },
            text = { Text("등록된 모든 장비와 이력, 사진이 삭제됩니다. 필요하다면 먼저 백업 내보내기를 진행해 주세요.") },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        onClearAllData()
                        onShowMessage("모든 데이터가 초기화되었습니다.")
                    },
                ) {
                    Text("초기화 실행")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("취소")
                }
            },
        )
    }

    if (showAiDebugLogDialog) {
        AiDebugLogDialog(onDismiss = { showAiDebugLogDialog = false })
    }
}
