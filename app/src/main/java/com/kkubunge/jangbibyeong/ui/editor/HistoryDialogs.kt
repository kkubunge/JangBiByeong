package com.kkubunge.jangbibyeong.ui.editor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kkubunge.jangbibyeong.model.GearHistoryEvent
import com.kkubunge.jangbibyeong.model.GearItem
import com.kkubunge.jangbibyeong.model.HistoryEventType
import com.kkubunge.jangbibyeong.model.PurchaseCondition
import com.kkubunge.jangbibyeong.ui.components.DateInputField
import com.kkubunge.jangbibyeong.ui.components.GearPhotoBox
import com.kkubunge.jangbibyeong.util.DateMoneyUtils
import com.kkubunge.jangbibyeong.util.PhotoStorage
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun HistoryEventEditorDialog(
    initialEvent: GearHistoryEvent? = null,
    fixedGear: GearItem? = null,
    selectableGears: List<GearItem> = emptyList(),
    defaultType: HistoryEventType = HistoryEventType.USAGE,
    onSave: (GearHistoryEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedGearId by remember {
        mutableStateOf(
            fixedGear?.id
                ?: initialEvent?.gearId
                ?: selectableGears.firstOrNull()?.id.orEmpty(),
        )
    }
    var gearDropdownExpanded by remember { mutableStateOf(false) }

    var type by remember { mutableStateOf(initialEvent?.type ?: defaultType) }
    var date by remember { mutableStateOf(initialEvent?.date ?: DateMoneyUtils.todayString()) }
    var title by remember { mutableStateOf(initialEvent?.title.orEmpty()) }
    var placeOrPartner by remember { mutableStateOf(initialEvent?.placeOrPartner.orEmpty()) }
    var costText by remember {
        mutableStateOf(initialEvent?.costAmount?.takeIf { it > 0L }?.toString().orEmpty())
    }
    var description by remember { mutableStateOf(initialEvent?.description.orEmpty()) }
    val photoPaths = remember {
        mutableStateListOf<String>().apply {
            addAll(initialEvent?.photoPaths.orEmpty())
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5),
    ) { uris ->
        scope.launch {
            uris.forEach { uri ->
                PhotoStorage.importPhotoFromUri(context, uri)?.let { photoPaths.add(it) }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initialEvent == null) "장비 이력 추가" else "이력 수정")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (fixedGear == null && selectableGears.isNotEmpty()) {
                    val selectedGearName = selectableGears.find { it.id == selectedGearId }?.name ?: "장비 선택"
                    ExposedDropdownMenuBox(
                        expanded = gearDropdownExpanded,
                        onExpandedChange = { gearDropdownExpanded = it },
                    ) {
                        OutlinedTextField(
                            value = selectedGearName,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("대상 장비") },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = gearDropdownExpanded)
                            },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth(),
                        )
                        ExposedDropdownMenu(
                            expanded = gearDropdownExpanded,
                            onDismissRequest = { gearDropdownExpanded = false },
                        ) {
                            selectableGears.forEach { g ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            if (g.brand.isNotBlank()) "[${g.brand}] ${g.name}" else g.name,
                                        )
                                    },
                                    onClick = {
                                        selectedGearId = g.id
                                        gearDropdownExpanded = false
                                    },
                                )
                            }
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    HistoryEventType.entries.forEach { item ->
                        FilterChip(
                            selected = type == item,
                            onClick = { type = item },
                            label = { Text("${item.emoji} ${item.label}") },
                        )
                    }
                }

                DateInputField(
                    label = "날짜",
                    value = date,
                    onValueChange = { date = it },
                    allowPartialOrUnknown = type == HistoryEventType.PURCHASE,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("이력 제목") },
                    placeholder = {
                        Text(
                            when (type) {
                                HistoryEventType.USAGE -> "예: 주말 연천 캠핑장 1박 2일 출격"
                                HistoryEventType.MAINTENANCE -> "예: 발수코팅 및 세척 점검"
                                HistoryEventType.UPGRADE -> "예: 전용 우레탄창 파츠 추가"
                                HistoryEventType.LOAN -> "예: 철수에게 주말 대여"
                                else -> "핵심 이력 한 줄 요약"
                            },
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = placeOrPartner,
                    onValueChange = { placeOrPartner = it },
                    label = {
                        Text(
                            when (type) {
                                HistoryEventType.USAGE -> "출격 장소 (선택)"
                                HistoryEventType.LOAN, HistoryEventType.RETURN -> "대여 상대방 (선택)"
                                else -> "매장 · 센터 · 거래처 (선택)"
                            },
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = costText,
                    onValueChange = { costText = it.filter(Char::isDigit) },
                    label = {
                        Text(
                            when {
                                type == HistoryEventType.PURCHASE -> "구매 금액 (원, 장비 영입 가격과 연동)"
                                type == HistoryEventType.SALE -> "회수 금액 (원, 장비 방출가와 연동)"
                                type.isAdditionalExpense -> "소요 비용 (원, 총 투입비에 합산됨)"
                                else -> "관련 금액 (원, 선택)"
                            },
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text("상세 메모 (선택)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedButton(
                    onClick = {
                        photoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                ) {
                    Icon(imageVector = Icons.Default.PhotoLibrary, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("인증샷 추가")
                }

                if (photoPaths.isNotEmpty()) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        photoPaths.forEachIndexed { idx, path ->
                            Box(modifier = Modifier.size(68.dp)) {
                                GearPhotoBox(
                                    photoPath = path,
                                    fallbackEmoji = "📷",
                                    modifier = Modifier.fillMaxSize(),
                                )
                                IconButton(
                                    onClick = { photoPaths.removeAt(idx) },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(20.dp)
                                        .background(Color.Black.copy(alpha = 0.65f), CircleShape),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "삭제",
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selectedGearId.isNotBlank(),
                onClick = {
                    val resolvedTitle = title.trim().ifBlank { "${type.label} 기록" }
                    val normalizedDate = if (type == HistoryEventType.PURCHASE) {
                        DateMoneyUtils.normalizeStoredDate(date)
                    } else {
                        date.trim().ifBlank { DateMoneyUtils.todayString() }
                    }
                    val event = GearHistoryEvent(
                        id = initialEvent?.id.orEmpty(),
                        gearId = selectedGearId,
                        type = type,
                        date = normalizedDate,
                        title = resolvedTitle,
                        description = description.trim(),
                        costAmount = costText.filter(Char::isDigit).toLongOrNull() ?: 0L,
                        placeOrPartner = placeOrPartner.trim(),
                        photoPaths = photoPaths.toList(),
                        createdAt = initialEvent?.createdAt ?: 0L,
                    )
                    onSave(event)
                },
            ) {
                Text("저장")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("취소")
            }
        },
    )
}

@Composable
fun MarkSoldDialog(
    gear: GearItem,
    onConfirm: (soldDate: String, soldPrice: Long, soldStore: String, memo: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var soldDate by remember { mutableStateOf(DateMoneyUtils.todayString()) }
    var soldPriceText by remember { mutableStateOf("") }
    var soldStore by remember { mutableStateOf("당근마켓") }
    var memo by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("💸 ${gear.name} 방출 기록") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "장비를 매각·방출해도 과거 사용 및 정비 이력은 그대로 영구 보존됩니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                DateInputField(
                    label = "방출일",
                    value = soldDate,
                    onValueChange = { soldDate = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = soldPriceText,
                    onValueChange = { soldPriceText = it.filter(Char::isDigit) },
                    label = { Text("방출 회수 금액 (원)") },
                    placeholder = { Text("무료 나눔이면 0") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = soldStore,
                    onValueChange = { soldStore = it },
                    label = { Text("거래 채널 (당근, 번개장터, 지인 등)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = memo,
                    onValueChange = { memo = it },
                    label = { Text("방출 메모 (선택)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        soldDate.trim().ifBlank { DateMoneyUtils.todayString() },
                        soldPriceText.filter(Char::isDigit).toLongOrNull() ?: 0L,
                        soldStore.trim(),
                        memo.trim(),
                    )
                },
            ) {
                Text("방출 완료 처리")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("취소") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AcquireWishlistDialog(
    gear: GearItem,
    onConfirm: (date: String, price: Long, store: String, condition: PurchaseCondition) -> Unit,
    onDismiss: () -> Unit,
) {
    var date by remember { mutableStateOf(DateMoneyUtils.todayString()) }
    var priceText by remember {
        mutableStateOf(gear.targetPrice.takeIf { it > 0L }?.toString().orEmpty())
    }
    var store by remember { mutableStateOf("") }
    var condition by remember { mutableStateOf(PurchaseCondition.NEW) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("🎉 ${gear.name} 영입 달성!") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                DateInputField(
                    label = "영입일",
                    value = date,
                    onValueChange = { date = it },
                    allowPartialOrUnknown = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = priceText,
                    onValueChange = { priceText = it.filter(Char::isDigit) },
                    label = { Text("실제 구매 금액 (원)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = store,
                    onValueChange = { store = it },
                    label = { Text("구매처") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(
                        DateMoneyUtils.normalizeStoredDate(date),
                        priceText.filter(Char::isDigit).toLongOrNull() ?: 0L,
                        store.trim(),
                        condition,
                    )
                },
            ) {
                Text("내 장비함에 넣기")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("취소") }
        },
    )
}
