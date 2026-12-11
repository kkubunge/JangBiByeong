package com.kkubunge.jangbibyeong.ui.editor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.kkubunge.jangbibyeong.ai.AiDebugLogger
import com.kkubunge.jangbibyeong.ai.AiGearSpecResult
import com.kkubunge.jangbibyeong.ai.GearSpecSearchService
import com.kkubunge.jangbibyeong.model.GearItem
import com.kkubunge.jangbibyeong.model.GearStatus
import com.kkubunge.jangbibyeong.model.HobbyCategory
import com.kkubunge.jangbibyeong.model.PurchaseCondition
import com.kkubunge.jangbibyeong.model.SpecEntry
import com.kkubunge.jangbibyeong.ui.components.AiDebugLogDialog
import com.kkubunge.jangbibyeong.ui.components.DateInputField
import com.kkubunge.jangbibyeong.ui.components.GearPhotoBox
import com.kkubunge.jangbibyeong.ui.components.copyTextToClipboard
import com.kkubunge.jangbibyeong.util.DateMoneyUtils
import com.kkubunge.jangbibyeong.util.PhotoStorage
import kotlinx.coroutines.launch
import java.io.File

private enum class PendingAiAction {
    NONE,
    TEXT_SEARCH,
    IMAGE_SEARCH,
    TRANSLATE_KO,
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GearEditorDialog(
    initialGear: GearItem?,
    categories: List<HobbyCategory>,
    geminiApiKey: String,
    preferKoreanNames: Boolean = true,
    initialPhotoPaths: List<String> = emptyList(),
    autoRecognizeInitialPhoto: Boolean = false,
    onSaveApiKey: (String) -> Unit,
    defaultStatus: GearStatus = GearStatus.ACTIVE,
    onSave: (GearItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val aiService = remember { GearSpecSearchService() }

    var categoryId by remember {
        mutableStateOf(
            initialGear?.categoryId
                ?: categories.firstOrNull()?.id
                ?: "camping",
        )
    }
    var subCategory by remember { mutableStateOf(initialGear?.subCategory.orEmpty()) }
    var name by remember { mutableStateOf(initialGear?.name.orEmpty()) }
    var brand by remember { mutableStateOf(initialGear?.brand.orEmpty()) }
    var nickname by remember { mutableStateOf(initialGear?.nickname.orEmpty()) }
    var status by remember { mutableStateOf(initialGear?.status ?: defaultStatus) }
    var condition by remember { mutableStateOf(initialGear?.purchaseCondition ?: PurchaseCondition.NEW) }
    var purchaseDate by remember {
        mutableStateOf(
            initialGear?.purchaseDate ?: if (defaultStatus == GearStatus.WISHLIST) "" else DateMoneyUtils.todayString(),
        )
    }
    var purchasePriceText by remember {
        mutableStateOf(
            initialGear?.purchasePrice?.takeIf { it > 0L }?.toString().orEmpty(),
        )
    }
    var purchaseStore by remember { mutableStateOf(initialGear?.purchaseStore.orEmpty()) }
    var warrantyEndDate by remember { mutableStateOf(initialGear?.warrantyEndDate.orEmpty()) }
    var serialNumber by remember { mutableStateOf(initialGear?.serialNumber.orEmpty()) }

    var soldDate by remember { mutableStateOf(initialGear?.soldDate.orEmpty()) }
    var soldPriceText by remember {
        mutableStateOf(
            initialGear?.soldPrice?.takeIf { it > 0L }?.toString().orEmpty(),
        )
    }
    var soldStore by remember { mutableStateOf(initialGear?.soldStore.orEmpty()) }

    var targetPriceText by remember {
        mutableStateOf(
            initialGear?.targetPrice?.takeIf { it > 0L }?.toString().orEmpty(),
        )
    }
    var purchaseLink by remember { mutableStateOf(initialGear?.purchaseLink.orEmpty()) }

    var rating by remember { mutableIntStateOf(initialGear?.rating ?: 0) }
    var manualUsageText by remember {
        mutableStateOf(
            initialGear?.manualUsageOffset?.takeIf { it > 0 }?.toString().orEmpty(),
        )
    }
    var memo by remember { mutableStateOf(initialGear?.memo.orEmpty()) }

    val specs = remember {
        mutableStateListOf<SpecEntry>().apply {
            addAll(initialGear?.specs.orEmpty())
        }
    }
    var newSpecKey by remember { mutableStateOf("") }
    var newSpecVal by remember { mutableStateOf("") }

    val photoPaths = remember {
        mutableStateListOf<String>().apply {
            addAll((initialGear?.photoPaths.orEmpty() + initialPhotoPaths).distinct())
        }
    }
    var draggingPhotoPath by remember { mutableStateOf<String?>(null) }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    var tempCameraFile by remember { mutableStateOf<File?>(null) }
    var validationError by remember { mutableStateOf<String?>(null) }

    // AI 스펙/이미지 검색 상태
    var isSearchingAi by remember { mutableStateOf(false) }
    var aiFeedbackMessage by remember { mutableStateOf<String?>(null) }
    var aiIsError by remember { mutableStateOf(false) }
    var showApiKeyPrompt by remember { mutableStateOf(false) }
    var showDebugLogDialog by remember { mutableStateOf(false) }
    var pendingAiAction by remember { mutableStateOf(PendingAiAction.NONE) }
    var tempApiKeyInput by remember { mutableStateOf(geminiApiKey) }
    var lastAiSummary by remember { mutableStateOf<String?>(null) }
    var lastAiPriceText by remember { mutableStateOf<String?>(null) }
    var lastAiSpecKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var userEditedMemo by remember { mutableStateOf(false) }

    fun applyAiResult(info: AiGearSpecResult, fromImage: Boolean) {
        name = info.officialName
        validationError = null
        if (info.brand.isNotBlank()) brand = info.brand
        if (info.subCategory.isNotBlank()) subCategory = info.subCategory
        if (categories.any { it.id == info.categoryId }) {
            categoryId = info.categoryId
        }
        if (info.estimatedPriceWon > 0L) {
            val newPriceStr = info.estimatedPriceWon.toString()
            if (status == GearStatus.WISHLIST && (targetPriceText.isBlank() || targetPriceText == lastAiPriceText)) {
                targetPriceText = newPriceStr
                lastAiPriceText = newPriceStr
            } else if (status != GearStatus.WISHLIST && (purchasePriceText.isBlank() || purchasePriceText == lastAiPriceText)) {
                purchasePriceText = newPriceStr
                lastAiPriceText = newPriceStr
            }
        }
        // 이전 AI 검색으로 자동 입력되었던 스펙 항목은 재검색 시 깔끔하게 교체한다.
        if (lastAiSpecKeys.isNotEmpty() && info.specs.isNotEmpty()) {
            specs.removeAll { s -> lastAiSpecKeys.any { it.equals(s.key, ignoreCase = true) } }
        }
        info.specs.forEachIndexed { idx, incoming ->
            val existingIdx = specs.indexOfFirst {
                it.key.equals(incoming.key, ignoreCase = true)
            }
            if (existingIdx >= 0) {
                specs[existingIdx] = incoming
            } else if (incoming.key == GearSpecSearchService.SPEC_KEY_BRAND_COUNTRY || idx == 0) {
                specs.add(0, incoming)
            } else {
                specs.add(incoming)
            }
        }
        if (info.specs.isNotEmpty()) {
            lastAiSpecKeys = info.specs.map { it.key }.toSet()
        }
        // 사용자가 직접 메모를 수정하지 않았거나 이전 AI가 채워 준 메모라면 새 AI 요약으로 자동 갱신한다.
        if (info.summary.isNotBlank() && (!userEditedMemo || memo.isBlank() || memo.trim() == lastAiSummary?.trim())) {
            memo = info.summary
            lastAiSummary = info.summary
        }
        aiIsError = false
        val brandLabel = listOf(
            info.brand,
            info.brandCountry.takeIf { it.isNotBlank() }?.let { "($it)" },
        ).filterNotNull().joinToString(" ")
        val sourceTag = if (fromImage) "📷 사진 이미지 검색 완료" else "✨ 이름 검색 완료"
        aiFeedbackMessage = buildString {
            append("✅ [$sourceTag] '${listOf(brandLabel, info.officialName).filter { it.isNotBlank() }.joinToString(" ")}' ")
            append("제품명과 스펙 ${info.specs.size}개 항목을 자동 업데이트했습니다.")
            if (info.estimatedPriceWon > 0L) {
                append(" (참고 시세: ${DateMoneyUtils.formatWon(info.estimatedPriceWon)})")
            }
        }
    }

    fun triggerAiTextSearch(activeKey: String) {
        if (name.isBlank()) {
            aiIsError = true
            aiFeedbackMessage = "먼저 장비 모델명(예: 알락 2, FE 24-70mm GM II)을 입력하거나 사진을 올려주세요."
            return
        }
        if (activeKey.isBlank()) {
            tempApiKeyInput = ""
            pendingAiAction = PendingAiAction.TEXT_SEARCH
            showApiKeyPrompt = true
            return
        }
        if (isSearchingAi) return

        isSearchingAi = true
        aiIsError = false
        aiFeedbackMessage = "Google AI가 인터넷에서 '${name.trim()}'의 제원과 브랜드 국가·시세를 검색하고 있습니다..."

        scope.launch {
            val result = aiService.searchGearSpecs(
                gearNameQuery = name,
                brandHint = brand,
                categories = categories,
                apiKey = activeKey,
                preferKoreanNames = preferKoreanNames,
            )
            isSearchingAi = false
            result.fold(
                onSuccess = { info -> applyAiResult(info, fromImage = false) },
                onFailure = { err ->
                    aiIsError = true
                    aiFeedbackMessage = err.message ?: "AI 스펙 검색에 실패했습니다."
                },
            )
        }
    }

    fun triggerTranslateToKorean(activeKey: String) {
        if (name.isBlank() && brand.isBlank()) {
            aiIsError = true
            aiFeedbackMessage = "한글로 변환할 장비 모델명이나 브랜드명을 먼저 입력해 주세요."
            return
        }
        if (isSearchingAi) return

        // API 키가 없을 때는 내장 브랜드 사전으로 1차 변환을 시도하고, 제품명 번역이 필요하면 키 입력 안내
        val localBrand = GearSpecSearchService.localizeBrandFallback(brand)
        if (activeKey.isBlank()) {
            if (localBrand != brand) {
                brand = localBrand
                aiIsError = false
                aiFeedbackMessage = "✅ 브랜드명을 '$localBrand'(으)로 한글 변환했습니다. 제품명까지 변환하려면 Gemini API 키를 등록해 주세요."
                return
            }
            tempApiKeyInput = ""
            pendingAiAction = PendingAiAction.TRANSLATE_KO
            showApiKeyPrompt = true
            return
        }

        isSearchingAi = true
        aiIsError = false
        aiFeedbackMessage = "🇰🇷 장비명과 브랜드명을 자연스러운 한글로 변환하고 있습니다..."

        scope.launch {
            val result = aiService.translateGearNameToKorean(
                gearName = name,
                brandName = brand,
                apiKey = activeKey,
            )
            isSearchingAi = false
            result.fold(
                onSuccess = { (koName, koBrand) ->
                    if (koName.isNotBlank()) name = koName
                    if (koBrand.isNotBlank()) brand = koBrand
                    aiIsError = false
                    aiFeedbackMessage = "✅ 한글 표기로 변환했습니다: ${listOf(brand, name).filter { it.isNotBlank() }.joinToString(" · ")}"
                },
                onFailure = { err ->
                    aiIsError = true
                    aiFeedbackMessage = err.message ?: "한글 변환에 실패했습니다."
                },
            )
        }
    }

    fun triggerAiPhotoRecognition(
        activeKey: String,
        targetPhotoRelativePath: String? = photoPaths.firstOrNull(),
    ) {
        if (targetPhotoRelativePath.isNullOrBlank()) {
            aiIsError = true
            aiFeedbackMessage = "먼저 장비 사진을 앨범에서 선택하거나 직접 촬영해 올려주세요."
            return
        }
        if (activeKey.isBlank()) {
            tempApiKeyInput = ""
            pendingAiAction = PendingAiAction.IMAGE_SEARCH
            showApiKeyPrompt = true
            return
        }
        if (isSearchingAi) return

        val photoFile = PhotoStorage.resolvePhotoFile(context, targetPhotoRelativePath)
        if (!photoFile.exists()) {
            aiIsError = true
            aiFeedbackMessage = "사진 파일을 찾을 수 없습니다."
            return
        }

        isSearchingAi = true
        aiIsError = false
        aiFeedbackMessage = "📷 Google AI가 업로드된 사진을 분석하여 제품명과 브랜드·스펙을 찾고 있습니다..."

        scope.launch {
            val result = aiService.recognizeGearFromPhotoFile(
                photoFile = photoFile,
                nameHint = name,
                categories = categories,
                apiKey = activeKey,
                preferKoreanNames = preferKoreanNames,
            )
            isSearchingAi = false
            result.fold(
                onSuccess = { info -> applyAiResult(info, fromImage = true) },
                onFailure = { err ->
                    aiIsError = true
                    aiFeedbackMessage = err.message ?: "사진에서 제품명을 인식하지 못했습니다."
                },
            )
        }
    }

    LaunchedEffect(initialPhotoPaths, autoRecognizeInitialPhoto) {
        if (autoRecognizeInitialPhoto && initialPhotoPaths.isNotEmpty()) {
            if (geminiApiKey.isNotBlank()) {
                triggerAiPhotoRecognition(geminiApiKey, initialPhotoPaths.first())
            } else {
                aiIsError = false
                aiFeedbackMessage = "📷 갤러리에서 공유받은 사진 ${initialPhotoPaths.size}장이 추가되었습니다. [올린 사진으로 제품명 · 브랜드 · 스펙 자동 업데이트]를 눌러 자동 인식해 보세요."
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8),
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                var firstNewPhoto: String? = null
                uris.forEach { uri ->
                    PhotoStorage.importPhotoFromUri(context, uri)?.let { saved ->
                        photoPaths.add(saved)
                        if (firstNewPhoto == null) firstNewPhoto = saved
                    }
                }
                val targetPhoto = firstNewPhoto
                if (targetPhoto != null) {
                    if (geminiApiKey.isNotBlank()) {
                        // 사진을 올리면 자동으로 이미지 검색을 실행해 제품명과 스펙을 업데이트한다.
                        triggerAiPhotoRecognition(geminiApiKey, targetPhoto)
                    } else {
                        aiIsError = false
                        aiFeedbackMessage = "📷 사진이 추가되었습니다. [사진으로 제품명·스펙 자동 업데이트] 버튼을 눌러 Gemini API 키를 등록하면 사진을 올릴 때마다 제품명이 자동 입력됩니다."
                    }
                }
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val file = tempCameraFile
        if (success && file != null && file.exists()) {
            scope.launch {
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file,
                )
                val savedPhoto = PhotoStorage.importPhotoFromUri(context, uri)
                file.delete()
                if (savedPhoto != null) {
                    photoPaths.add(savedPhoto)
                    if (geminiApiKey.isNotBlank()) {
                        triggerAiPhotoRecognition(geminiApiKey, savedPhoto)
                    } else {
                        aiIsError = false
                        aiFeedbackMessage = "📷 촬영한 사진이 추가되었습니다. 아래 이미지 검색 버튼을 눌러 제품명과 스펙을 자동으로 채워보세요."
                    }
                }
            }
        }
    }

    val scrollState = rememberScrollState()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                // 상단 헤더
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onDismiss) {
                            Icon(imageVector = Icons.Default.Close, contentDescription = "닫기")
                        }
                        Text(
                            text = if (initialGear == null) "새 장비 등록" else "장비 정보 수정",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Button(
                        onClick = {
                            if (name.isBlank()) {
                                validationError = "장비 이름(모델명)을 입력하거나 사진을 올려 자동 인식해 주세요."
                                return@Button
                            }
                            val finalSpecs = specs.toMutableList()
                            if (newSpecKey.isNotBlank() && newSpecVal.isNotBlank()) {
                                finalSpecs += SpecEntry(newSpecKey.trim(), newSpecVal.trim())
                            }
                            val item = GearItem(
                                id = initialGear?.id.orEmpty(),
                                categoryId = categoryId,
                                subCategory = subCategory.trim(),
                                name = name.trim(),
                                brand = brand.trim(),
                                nickname = nickname.trim(),
                                status = status,
                                purchaseCondition = condition,
                                purchaseDate = DateMoneyUtils.normalizeStoredDate(purchaseDate),
                                purchasePrice = purchasePriceText.filter { it.isDigit() }.toLongOrNull() ?: 0L,
                                purchaseStore = purchaseStore.trim(),
                                warrantyEndDate = warrantyEndDate.trim(),
                                serialNumber = serialNumber.trim(),
                                soldDate = if (status == GearStatus.SOLD) {
                                    soldDate.trim().ifBlank { DateMoneyUtils.todayString() }
                                } else {
                                    soldDate.trim()
                                },
                                soldPrice = soldPriceText.filter { it.isDigit() }.toLongOrNull() ?: 0L,
                                soldStore = soldStore.trim(),
                                targetPrice = targetPriceText.filter { it.isDigit() }.toLongOrNull() ?: 0L,
                                purchaseLink = purchaseLink.trim(),
                                rating = rating,
                                specs = finalSpecs,
                                memo = memo.trim(),
                                photoPaths = photoPaths.toList(),
                                manualUsageOffset = manualUsageText.filter { it.isDigit() }.toIntOrNull() ?: 0,
                                createdAt = initialGear?.createdAt ?: 0L,
                            )
                            onSave(item)
                        },
                    ) {
                        Text("저장")
                    }
                }

                HorizontalDivider()

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (validationError != null) {
                        Text(
                            text = validationError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    // 1. 사진 업로드 & Google AI 이미지 검색 영역 (사진을 올리면 자동으로 제품명·스펙 업데이트!)
                    Text(
                        text = "1. 장비 사진 (올리면 Google AI가 제품명·스펙 자동 인식)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                galleryLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            enabled = !isSearchingAi,
                        ) {
                            Icon(imageVector = Icons.Default.PhotoLibrary, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("앨범에서 사진 올리기")
                        }
                        OutlinedButton(
                            onClick = {
                                val (file, uri) = PhotoStorage.createTempCameraUri(context)
                                tempCameraFile = file
                                cameraLauncher.launch(uri)
                            },
                            enabled = !isSearchingAi,
                        ) {
                            Icon(imageVector = Icons.Default.PhotoCamera, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("카메라 촬영")
                        }
                    }

                    if (photoPaths.isNotEmpty()) {
                        val photoStepPx = with(density) { (96.dp + 10.dp).toPx() }
                        val highlightColor = MaterialTheme.colorScheme.primary

                        if (photoPaths.size > 1) {
                            Text(
                                text = "💡 사진을 길게 눌러 좌/우로 드래그하면 순서를 바꿀 수 있습니다 (1번이 대표 사진)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(
                                    state = rememberScrollState(),
                                    enabled = draggingPhotoPath == null,
                                )
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            photoPaths.forEachIndexed { idx, path ->
                                key(path) {
                                    val isDragging = draggingPhotoPath == path
                                    Box(
                                        modifier = Modifier
                                            .size(96.dp)
                                            .zIndex(if (isDragging) 10f else 0f)
                                            .graphicsLayer {
                                                if (isDragging) {
                                                    translationX = dragOffsetX
                                                    scaleX = 1.08f
                                                    scaleY = 1.08f
                                                    shadowElevation = 12f
                                                }
                                            }
                                            .then(
                                                if (isDragging) {
                                                    Modifier.border(
                                                        width = 2.5.dp,
                                                        color = highlightColor,
                                                        shape = RoundedCornerShape(14.dp),
                                                    )
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .pointerInput(path) {
                                                detectDragGesturesAfterLongPress(
                                                    onDragStart = {
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        draggingPhotoPath = path
                                                        dragOffsetX = 0f
                                                    },
                                                    onDragEnd = {
                                                        draggingPhotoPath = null
                                                        dragOffsetX = 0f
                                                    },
                                                    onDragCancel = {
                                                        draggingPhotoPath = null
                                                        dragOffsetX = 0f
                                                    },
                                                    onDrag = { change, dragAmount ->
                                                        change.consume()
                                                        dragOffsetX += dragAmount.x
                                                        val currentIndex = photoPaths.indexOf(path)
                                                        if (currentIndex >= 0) {
                                                            if (dragOffsetX > photoStepPx * 0.55f && currentIndex < photoPaths.lastIndex) {
                                                                val moved = photoPaths.removeAt(currentIndex)
                                                                photoPaths.add(currentIndex + 1, moved)
                                                                dragOffsetX -= photoStepPx
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            } else if (dragOffsetX < -photoStepPx * 0.55f && currentIndex > 0) {
                                                                val moved = photoPaths.removeAt(currentIndex)
                                                                photoPaths.add(currentIndex - 1, moved)
                                                                dragOffsetX += photoStepPx
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                            }
                                                        }
                                                    },
                                                )
                                            },
                                    ) {
                                        GearPhotoBox(
                                            photoPath = path,
                                            fallbackEmoji = "📷",
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clickable(enabled = !isSearchingAi && draggingPhotoPath == null) {
                                                    triggerAiPhotoRecognition(geminiApiKey, path)
                                                },
                                        )
                                        // 1번 대표 사진 배지 / 순번 배지
                                        Surface(
                                            color = if (idx == 0) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                Color.Black.copy(alpha = 0.65f)
                                            },
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .padding(4.dp),
                                        ) {
                                            Text(
                                                text = if (idx == 0) "대표" else "${idx + 1}",
                                                color = if (idx == 0) {
                                                    MaterialTheme.colorScheme.onPrimary
                                                } else {
                                                    Color.White
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                val removeIdx = photoPaths.indexOf(path)
                                                if (removeIdx >= 0) photoPaths.removeAt(removeIdx)
                                            },
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp)
                                                .size(24.dp)
                                                .background(Color.Black.copy(alpha = 0.65f), CircleShape),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "사진 삭제",
                                                tint = Color.White,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        FilledTonalButton(
                            onClick = {
                                triggerAiPhotoRecognition(geminiApiKey, photoPaths.lastOrNull())
                            },
                            enabled = !isSearchingAi,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (isSearchingAi) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Google AI 이미지 분석 중...")
                            } else {
                                Icon(imageVector = Icons.Default.ImageSearch, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("올린 사진으로 제품명 · 브랜드 · 스펙 자동 업데이트")
                            }
                        }
                    }

                    // 2. 장비 모델명 & 텍스트 기반 Google AI 스펙 자동 검색
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "2. 장비 이름 · 텍스트 기반 AI 스펙 검색",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        TextButton(onClick = { showDebugLogDialog = true }) {
                            Text("📜 디버그 로그")
                        }
                    }
                    OutlinedTextField(
                        value = name,
                        onValueChange = {
                            name = it
                            validationError = null
                        },
                        label = { Text("장비 모델명 *") },
                        placeholder = { Text("사진을 올리면 자동 입력되며 직접 입력도 가능합니다") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = { triggerAiTextSearch(geminiApiKey) },
                            enabled = !isSearchingAi,
                            modifier = Modifier.weight(1.4f),
                        ) {
                            if (isSearchingAi) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("AI 검색 중...")
                            } else {
                                Icon(imageVector = Icons.Default.AutoAwesome, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("스펙 자동 채우기")
                            }
                        }
                        OutlinedButton(
                            onClick = { triggerTranslateToKorean(geminiApiKey) },
                            enabled = !isSearchingAi && (name.isNotBlank() || brand.isNotBlank()),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(imageVector = Icons.Default.Translate, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("한글로 변환")
                        }
                    }

                    aiFeedbackMessage?.let { msg ->
                        ElevatedCard(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (aiIsError) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                                if (!isSearchingAi) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        TextButton(
                                            onClick = {
                                                tempApiKeyInput = geminiApiKey
                                                pendingAiAction = if (photoPaths.isNotEmpty() && name.isBlank()) {
                                                    PendingAiAction.IMAGE_SEARCH
                                                } else {
                                                    PendingAiAction.TEXT_SEARCH
                                                }
                                                showApiKeyPrompt = true
                                            },
                                        ) {
                                            Text(if (geminiApiKey.isBlank()) "🔑 API 키 입력" else "🔑 API 키 변경")
                                        }
                                        TextButton(
                                            onClick = {
                                                copyTextToClipboard(
                                                    context = context,
                                                    label = "AI_Debug_Log",
                                                    text = AiDebugLogger.exportAllAsText(),
                                                )
                                            },
                                        ) {
                                            Text("📋 로그 복사")
                                        }
                                        OutlinedButton(onClick = { showDebugLogDialog = true }) {
                                            Text("🔍 상세 로그 보기")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = brand,
                            onValueChange = { brand = it },
                            label = { Text("브랜드/제조사") },
                            placeholder = { Text("예: 힐레베르그, Sony") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = subCategory,
                            onValueChange = { subCategory = it },
                            label = { Text("세부 품목") },
                            placeholder = { Text("예: 텐트, 줌렌즈") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    OutlinedTextField(
                        value = nickname,
                        onValueChange = { nickname = it },
                        label = { Text("애칭 (선택)") },
                        placeholder = { Text("예: 동계 주력기, 금계륵2") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // 취미 카테고리
                    Text(
                        text = "취미 카테고리",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        categories.forEach { cat ->
                            FilterChip(
                                selected = categoryId == cat.id,
                                onClick = { categoryId = cat.id },
                                label = { Text("${cat.emoji} ${cat.name}") },
                            )
                        }
                    }

                    // 상태 선택
                    Text(
                        text = "현재 보유 상태",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        GearStatus.entries.forEach { item ->
                            FilterChip(
                                selected = status == item,
                                onClick = { status = item },
                                label = { Text(item.label) },
                            )
                        }
                    }

                    HorizontalDivider()

                    // 스펙 항목 (AI 자동 검색 시 브랜드 국가 및 제원이 바로 채워지는 영역)
                    Text(
                        text = "상세 스펙 (브랜드 국가 · 무게 · 사이즈 · 규격 등)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    specs.forEachIndexed { idx, spec ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "• ${spec.key}: ${spec.value}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { specs.removeAt(idx) }) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "스펙 삭제",
                                )
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = newSpecKey,
                            onValueChange = { newSpecKey = it },
                            label = { Text("항목명") },
                            placeholder = { Text("예: 브랜드 국가, 무게") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = newSpecVal,
                            onValueChange = { newSpecVal = it },
                            label = { Text("스펙 값") },
                            placeholder = { Text("예: 🇸🇪 스웨덴, 1.2kg") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = {
                                if (newSpecKey.isNotBlank() && newSpecVal.isNotBlank()) {
                                    specs += SpecEntry(newSpecKey.trim(), newSpecVal.trim())
                                    newSpecKey = ""
                                    newSpecVal = ""
                                }
                            },
                        ) {
                            Icon(imageVector = Icons.Default.Add, contentDescription = "스펙 추가")
                        }
                    }

                    HorizontalDivider()

                    if (status == GearStatus.WISHLIST) {
                        Text(
                            text = "위시리스트 목표 정보",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        OutlinedTextField(
                            value = targetPriceText,
                            onValueChange = { targetPriceText = it.filter(Char::isDigit) },
                            label = { Text("목표 예산 (원)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = purchaseLink,
                            onValueChange = { purchaseLink = it },
                            label = { Text("구매 링크 / 참고 URL") },
                            placeholder = { Text("https://...") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text(
                            text = "영입 · 보증 정보",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            PurchaseCondition.entries.forEach { cond ->
                                FilterChip(
                                    selected = condition == cond,
                                    onClick = { condition = cond },
                                    label = { Text(cond.label) },
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            DateInputField(
                                label = "영입일",
                                value = purchaseDate,
                                onValueChange = { purchaseDate = it },
                                allowPartialOrUnknown = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = purchasePriceText,
                                onValueChange = { purchasePriceText = it.filter(Char::isDigit) },
                                label = { Text("구매 금액 (원)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = purchaseStore,
                                onValueChange = { purchaseStore = it },
                                label = { Text("구매처") },
                                placeholder = { Text("공식몰, 당근 등") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            DateInputField(
                                label = "보증 만료일 (선택)",
                                value = warrantyEndDate,
                                onValueChange = { warrantyEndDate = it },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = serialNumber,
                                onValueChange = { serialNumber = it },
                                label = { Text("시리얼 넘버 (선택)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = manualUsageText,
                                onValueChange = { manualUsageText = it.filter(Char::isDigit) },
                                label = { Text("기존 누적 사용횟수") },
                                placeholder = { Text("0") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    if (status == GearStatus.SOLD) {
                        HorizontalDivider()
                        Text(
                            text = "방출 · 매각 정보",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            DateInputField(
                                label = "방출일",
                                value = soldDate,
                                onValueChange = { soldDate = it },
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = soldPriceText,
                                onValueChange = { soldPriceText = it.filter(Char::isDigit) },
                                label = { Text("방출 회수 금액 (원)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        OutlinedTextField(
                            value = soldStore,
                            onValueChange = { soldStore = it },
                            label = { Text("거래처 (당근, 번개장터, 지인 등)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    HorizontalDivider()

                    // 만족도 & 메모
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "만족도:",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        (1..5).forEach { star ->
                            Icon(
                                imageVector = if (star <= rating) Icons.Default.Star else Icons.Default.StarBorder,
                                contentDescription = "${star}점",
                                tint = if (star <= rating) Color(0xFFF59E0B) else MaterialTheme.colorScheme.outline,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clickable { rating = if (rating == star) 0 else star },
                            )
                        }
                    }

                    OutlinedTextField(
                        value = memo,
                        onValueChange = {
                            memo = it
                            userEditedMemo = it.isNotBlank() && it.trim() != lastAiSummary?.trim()
                        },
                        label = { Text("장비 메모 / 총평") },
                        placeholder = { Text("장단점, 세팅 팁, 구매 배경 등을 자유롭게 기록하세요.") },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused) {
                                    scope.launch {
                                        kotlinx.coroutines.delay(180)
                                        scrollState.animateScrollTo(scrollState.maxValue)
                                    }
                                }
                            },
                    )

                    Spacer(modifier = Modifier.height(64.dp))
                }
            }
        }
    }

    if (showApiKeyPrompt) {
        AlertDialog(
            onDismissRequest = { showApiKeyPrompt = false },
            title = { Text("🤖 Google Gemini API 키 입력") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Google AI 이미지 검색(사진으로 제품명 자동 인식) 및 인터넷 스펙 검색을 사용하려면 Gemini API 키를 한 번만 등록해 주세요. (설정 탭에서도 언제든 변경할 수 있습니다.)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = tempApiKeyInput,
                        onValueChange = { tempApiKeyInput = it },
                        label = { Text("Gemini API Key") },
                        placeholder = { Text("AIza... 또는 AQ...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = tempApiKeyInput.isNotBlank(),
                    onClick = {
                        val cleaned = tempApiKeyInput.trim()
                        onSaveApiKey(cleaned)
                        showApiKeyPrompt = false
                        when (pendingAiAction) {
                            PendingAiAction.IMAGE_SEARCH ->
                                triggerAiPhotoRecognition(cleaned, photoPaths.lastOrNull())
                            PendingAiAction.TRANSLATE_KO ->
                                triggerTranslateToKorean(cleaned)
                            PendingAiAction.TEXT_SEARCH, PendingAiAction.NONE ->
                                if (photoPaths.isNotEmpty() && name.isBlank()) {
                                    triggerAiPhotoRecognition(cleaned, photoPaths.lastOrNull())
                                } else {
                                    triggerAiTextSearch(cleaned)
                                }
                        }
                    },
                ) {
                    Text("저장 후 자동 인식")
                }
            },
            dismissButton = {
                TextButton(onClick = { showApiKeyPrompt = false }) {
                    Text("취소")
                }
            },
        )
    }

    if (showDebugLogDialog) {
        AiDebugLogDialog(onDismiss = { showDebugLogDialog = false })
    }
}
