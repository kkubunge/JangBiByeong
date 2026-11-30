package com.kkubunge.jangbibyeong.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kkubunge.jangbibyeong.model.GearStatus
import com.kkubunge.jangbibyeong.update.RemoteVersionInfo
import com.kkubunge.jangbibyeong.update.UpdateUiState
import com.kkubunge.jangbibyeong.util.DateMoneyUtils
import com.kkubunge.jangbibyeong.util.PhotoStorage

@Composable
fun GearPhotoBox(
    photoPath: String?,
    fallbackEmoji: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    maxDecodePx: Int = 512,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val context = LocalContext.current
    var bitmap by remember(photoPath, maxDecodePx) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(photoPath, maxDecodePx) {
        bitmap = if (!photoPath.isNullOrBlank()) {
            PhotoStorage.loadImageBitmap(context, photoPath, maxDecodePx)
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val loaded = bitmap
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = "장비 사진",
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = fallbackEmoji,
                style = MaterialTheme.typography.headlineMedium,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FullScreenPhotoViewerDialog(
    photoPaths: List<String>,
    initialIndex: Int,
    onDismiss: () -> Unit,
) {
    if (photoPaths.isEmpty()) return
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, photoPaths.lastIndex),
        pageCount = { photoPaths.size },
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                GearPhotoBox(
                    photoPath = photoPaths[page],
                    fallbackEmoji = "📷",
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = 0.dp,
                    maxDecodePx = 1440,
                    contentScale = ContentScale.Fit,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.6f),
                    shape = CircleShape,
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${photoPaths.size}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.6f), CircleShape),
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "닫기",
                        tint = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
fun StatusBadge(status: GearStatus) {
    val (bg, fg) = when (status) {
        GearStatus.ACTIVE -> Color(0xFF10B981).copy(alpha = 0.16f) to Color(0xFF059669)
        GearStatus.STORED -> Color(0xFF3B82F6).copy(alpha = 0.16f) to Color(0xFF2563EB)
        GearStatus.MAINTENANCE -> Color(0xFFF59E0B).copy(alpha = 0.18f) to Color(0xFFD97706)
        GearStatus.LOANED -> Color(0xFF8B5CF6).copy(alpha = 0.16f) to Color(0xFF7C3AED)
        GearStatus.SOLD -> Color(0xFF64748B).copy(alpha = 0.18f) to Color(0xFF475569)
        GearStatus.WISHLIST -> Color(0xFFEC4899).copy(alpha = 0.16f) to Color(0xFFDB2777)
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
    ) {
        Text(
            text = status.shortLabel,
            color = fg,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateInputField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "YYYY-MM-DD",
) {
    var showPicker by remember { mutableStateOf(false) }

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = true,
        modifier = modifier,
        trailingIcon = {
            IconButton(onClick = { showPicker = true }) {
                Icon(
                    imageVector = Icons.Default.CalendarMonth,
                    contentDescription = "달력에서 선택",
                )
            }
        },
    )

    if (showPicker) {
        val initialMillis = DateMoneyUtils.parseEpochDay(value)?.let { it * 86_400_000L }
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            onValueChange(DateMoneyUtils.epochMillisToDateString(millis))
                        }
                        showPicker = false
                    },
                ) {
                    Text("선택")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text("취소")
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@Composable
fun UpdateBannerCard(
    updateState: UpdateUiState,
    skippedVersionCode: Int,
    onStartUpdate: (RemoteVersionInfo) -> Unit,
    onRetryInstall: (RemoteVersionInfo, String) -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onSkipVersion: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (updateState) {
        is UpdateUiState.UpdateAvailable -> {
            if (updateState.info.versionCode == skippedVersionCode) return
            ElevatedCard(
                modifier = modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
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
                                text = "새 업데이트 출시 · v${updateState.info.versionName}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            if (updateState.info.releaseNotes.isNotBlank()) {
                                Text(
                                    text = updateState.info.releaseNotes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { onSkipVersion(updateState.info.versionCode) }) {
                            Text("나중에")
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Button(onClick = { onStartUpdate(updateState.info) }) {
                            Text("바로 업데이트")
                        }
                    }
                }
            }
        }

        is UpdateUiState.Downloading -> {
            ElevatedCard(
                modifier = modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val pct = (updateState.progressFraction * 100).toInt()
                    Text(
                        text = "업데이트 다운로드 중... ($pct%)",
                        style = MaterialTheme.typography.titleSmall,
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
            }
        }

        is UpdateUiState.NeedsInstallPermission -> {
            ElevatedCard(
                modifier = modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "설치 권한 허용 후 즉시 업데이트됩니다",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "'출처를 알 수 없는 앱 설치'를 허용하면 이미 받아둔 APK로 바로 덮어쓰기 업데이트를 실행합니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        OutlinedButton(onClick = onOpenPermissionSettings) {
                            Text("권한 설정 열기")
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                onRetryInstall(updateState.info, updateState.downloadedApkPath)
                            },
                        ) {
                            Text("설치 실행")
                        }
                    }
                }
            }
        }

        is UpdateUiState.ReadyToInstall -> {
            ElevatedCard(
                modifier = modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "다운로드 완료 · v${updateState.info.versionName}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "설치 창이 닫혔다면 오른쪽 버튼을 눌러 업데이트하세요.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(
                        onClick = {
                            onRetryInstall(updateState.info, updateState.downloadedApkPath)
                        },
                    ) {
                        Text("설치하기")
                    }
                }
            }
        }

        else -> Unit
    }
}
