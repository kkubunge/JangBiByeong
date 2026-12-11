package com.kkubunge.jangbibyeong.ui.detail

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kkubunge.jangbibyeong.ai.GearSpecSearchService
import com.kkubunge.jangbibyeong.domain.GearAnalytics
import com.kkubunge.jangbibyeong.model.GearHistoryEvent
import com.kkubunge.jangbibyeong.model.GearItem
import com.kkubunge.jangbibyeong.model.GearStatus
import com.kkubunge.jangbibyeong.model.HistoryEventType
import com.kkubunge.jangbibyeong.model.HobbyCategory
import com.kkubunge.jangbibyeong.model.PurchaseCondition
import com.kkubunge.jangbibyeong.ui.components.FullScreenPhotoViewerDialog
import com.kkubunge.jangbibyeong.ui.components.GearPhotoBox
import com.kkubunge.jangbibyeong.ui.components.StatusBadge
import com.kkubunge.jangbibyeong.ui.editor.AcquireWishlistDialog
import com.kkubunge.jangbibyeong.ui.editor.HistoryEventEditorDialog
import com.kkubunge.jangbibyeong.ui.editor.MarkSoldDialog
import com.kkubunge.jangbibyeong.util.DateMoneyUtils

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GearDetailOverlay(
    gear: GearItem,
    category: HobbyCategory?,
    events: List<GearHistoryEvent>,
    onBack: () -> Unit,
    onEditGear: () -> Unit,
    onDeleteGear: () -> Unit,
    onAddEvent: (GearHistoryEvent) -> Unit,
    onUpdateEvent: (GearHistoryEvent) -> Unit,
    onDeleteEvent: (String) -> Unit,
    onMarkSold: (String, Long, String, String) -> Unit,
    onAcquireWishlist: (String, Long, String, PurchaseCondition) -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val gearEvents = remember(gear.id, events) {
        events
            .filter { it.gearId == gear.id }
            .sortedWith(compareByDescending<GearHistoryEvent> { it.date }.thenByDescending { it.createdAt })
    }
    val metrics = remember(gear, gearEvents) {
        GearAnalytics.computeGearMetrics(gear, gearEvents)
    }

    var viewerPhotos by remember { mutableStateOf<List<String>?>(null) }
    var viewerInitialIndex by remember { mutableIntStateOf(0) }

    var eventDialogDefaultType by remember { mutableStateOf<HistoryEventType?>(null) }
    var editingEvent by remember { mutableStateOf<GearHistoryEvent?>(null) }
    var showMarkSoldDialog by remember { mutableStateOf(false) }
    var showAcquireDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            // 상단 툴바
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "뒤로",
                        )
                    }
                    Text(
                        text = category?.let { "${it.emoji} ${it.name}" } ?: "장비 상세",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Row {
                    IconButton(onClick = onEditGear) {
                        Icon(imageVector = Icons.Default.Edit, contentDescription = "수정")
                    }
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "삭제",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            HorizontalDivider()

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 사진 캐러셀
                if (gear.photoPaths.isNotEmpty()) {
                    item {
                        val pagerState = rememberPagerState(pageCount = { gear.photoPaths.size })
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(250.dp),
                        ) {
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.fillMaxSize(),
                            ) { page ->
                                GearPhotoBox(
                                    photoPath = gear.photoPaths[page],
                                    fallbackEmoji = category?.emoji ?: "🧰",
                                    cornerRadius = 0.dp,
                                    maxDecodePx = 1080,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clickable {
                                            viewerPhotos = gear.photoPaths
                                            viewerInitialIndex = page
                                        },
                                )
                            }
                            if (gear.photoPaths.size > 1) {
                                Surface(
                                    color = Color.Black.copy(alpha = 0.55f),
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(12.dp),
                                ) {
                                    Text(
                                        text = "${pagerState.currentPage + 1} / ${gear.photoPaths.size}",
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // 타이틀 및 빠른 액션
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StatusBadge(gear.status)
                            if (gear.subCategory.isNotBlank()) {
                                Text(
                                    text = gear.subCategory,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (gear.rating > 0) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = null,
                                        tint = Color(0xFFF59E0B),
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "${gear.rating}.0",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }

                        val brandCountry = remember(gear.specs) {
                            GearSpecSearchService.findBrandCountry(gear.specs)
                        }
                        if (gear.brand.isNotBlank() || !brandCountry.isNullOrBlank()) {
                            Text(
                                text = listOfNotNull(
                                    gear.brand.takeIf { it.isNotBlank() },
                                    brandCountry,
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }

                        Text(
                            text = gear.name,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                        )

                        if (gear.nickname.isNotBlank()) {
                            Text(
                                text = "애칭: \"${gear.nickname}\"",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        // 빠른 액션 버튼들
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (gear.status == GearStatus.WISHLIST) {
                                Button(onClick = { showAcquireDialog = true }) {
                                    Text("🎉 영입 완료로 전환")
                                }
                                if (gear.purchaseLink.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = {
                                            runCatching {
                                                val url = if (gear.purchaseLink.startsWith("http")) {
                                                    gear.purchaseLink
                                                } else {
                                                    "https://${gear.purchaseLink}"
                                                }
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                            }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.OpenInNew,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("구매 링크")
                                    }
                                }
                            } else {
                                FilledTonalButton(
                                    onClick = { eventDialogDefaultType = HistoryEventType.USAGE },
                                ) {
                                    Text("🏕️ 출격·사용 기록")
                                }
                                OutlinedButton(
                                    onClick = { eventDialogDefaultType = HistoryEventType.MAINTENANCE },
                                ) {
                                    Text("🧰 정비·튜닝")
                                }
                                if (gear.status != GearStatus.SOLD) {
                                    OutlinedButton(onClick = { showMarkSoldDialog = true }) {
                                        Text("💸 방출 처리")
                                    }
                                }
                            }
                        }
                    }
                }

                // 경제성 & 뽕뽑기 분석 카드
                if (gear.status != GearStatus.WISHLIST) {
                    item {
                        ElevatedCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "💰 비용 · 뽕 뽑기 리포트",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )

                                MetricRow("영입 가격 (${gear.purchaseCondition.label})", DateMoneyUtils.formatWon(gear.purchasePrice))
                                if (metrics.extraExpense > 0L) {
                                    MetricRow("추가 정비 · 튜닝 지출", "+${DateMoneyUtils.formatWon(metrics.extraExpense)}")
                                }
                                MetricRow(
                                    label = "총 투입 금액",
                                    value = DateMoneyUtils.formatWon(metrics.totalInvested),
                                    bold = true,
                                )

                                if (gear.status == GearStatus.SOLD) {
                                    MetricRow("방출 회수 금액 (${gear.soldDate})", DateMoneyUtils.formatWon(gear.soldPrice))
                                    val diff = metrics.saleProfitOrLoss ?: 0L
                                    MetricRow(
                                        label = if (diff >= 0) "방출 차익" else "총 실사용 감가액",
                                        value = DateMoneyUtils.formatWon(kotlin.math.abs(diff)),
                                        highlightColor = if (diff >= 0) Color(0xFF059669) else MaterialTheme.colorScheme.tertiary,
                                        bold = true,
                                    )
                                }

                                HorizontalDivider()

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    MiniStatBox(
                                        title = "누적 출격",
                                        value = "${metrics.usageCount}회",
                                        sub = metrics.costPerUse?.let { "회당 ${DateMoneyUtils.formatCompactWon(it)}" }
                                            ?: "출격 기록 전",
                                        modifier = Modifier.weight(1f),
                                    )
                                    MiniStatBox(
                                        title = "보유 기간",
                                        value = metrics.holdingDays?.let { DateMoneyUtils.formatDurationLabel(it) } ?: "-",
                                        sub = metrics.costPerDay?.let { "일평균 ${DateMoneyUtils.formatWon(it)}" }
                                            ?: DateMoneyUtils.formatDisplayDate(gear.purchaseDate, "영입일 모름"),
                                        modifier = Modifier.weight(1f),
                                    )
                                }

                                metrics.warrantyRemainingDays?.let { rem ->
                                    val warrantyText = if (rem >= 0) {
                                        "🛡️ 무상 보증 만료까지 ${rem}일 남음 (${gear.warrantyEndDate})"
                                    } else {
                                        "보증 기간 만료 (${gear.warrantyEndDate})"
                                    }
                                    Text(
                                        text = warrantyText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (rem in 0..60) {
                                            MaterialTheme.colorScheme.tertiary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                        }
                    }
                } else {
                    item {
                        ElevatedCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "🎯 목표 예산: ${DateMoneyUtils.formatWon(gear.targetPrice)}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (gear.memo.isNotBlank()) {
                                    Text(
                                        text = gear.memo,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }
                    }
                }

                // 상세 스펙 & 기본 정보 카드 (깔끔한 2열 테이블)
                if (
                    gear.specs.isNotEmpty() ||
                    gear.status != GearStatus.WISHLIST ||
                    gear.purchaseDate.isNotBlank() ||
                    gear.purchaseStore.isNotBlank() ||
                    gear.serialNumber.isNotBlank() ||
                    (gear.memo.isNotBlank() && gear.status != GearStatus.WISHLIST)
                ) {
                    item {
                        val purchaseRows = buildList {
                            if (gear.status != GearStatus.WISHLIST || gear.purchaseDate.isNotBlank()) {
                                add("영입일" to DateMoneyUtils.formatDisplayDate(gear.purchaseDate))
                            }
                            if (gear.purchaseStore.isNotBlank()) add("구매처" to gear.purchaseStore)
                            if (gear.serialNumber.isNotBlank()) add("시리얼 번호" to gear.serialNumber)
                        }
                        val specRows = gear.specs.map { it.key to formatSpecValueForTable(it.value) }

                        OutlinedCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = "📋 제원 · 구매 상세",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )

                                if (purchaseRows.isNotEmpty()) {
                                    SpecTable(rows = purchaseRows)
                                }

                                if (specRows.isNotEmpty()) {
                                    if (purchaseRows.isNotEmpty()) {
                                        Text(
                                            text = "제품 제원",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    SpecTable(rows = specRows)
                                }

                                if (gear.memo.isNotBlank()) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = gear.memo,
                                            style = MaterialTheme.typography.bodyMedium,
                                            lineHeight = 20.sp,
                                            modifier = Modifier.padding(12.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 생애주기 이력 타임라인 헤더
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "🕒 장비 이력 타임라인 (${gearEvents.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        TextButton(
                            onClick = { eventDialogDefaultType = HistoryEventType.NOTE },
                        ) {
                            Icon(imageVector = Icons.Default.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("이력 추가")
                        }
                    }
                }

                if (gearEvents.isEmpty()) {
                    item {
                        Text(
                            text = "아직 기록된 이력이 없습니다. 첫 출격이나 정비 기록을 남겨보세요!",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                } else {
                    items(gearEvents, key = { it.id }) { evt ->
                        OutlinedCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = "${evt.type.emoji} ${evt.type.label}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = DateMoneyUtils.formatDisplayDate(evt.date, "날짜 모름"),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Row {
                                        IconButton(
                                            onClick = { editingEvent = evt },
                                            modifier = Modifier.size(28.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = "이력 수정",
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteEvent(evt.id) },
                                            modifier = Modifier.size(28.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "이력 삭제",
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = evt.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )

                                if (evt.placeOrPartner.isNotBlank() || evt.costAmount > 0L) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        if (evt.placeOrPartner.isNotBlank()) {
                                            Text(
                                                text = "📍 ${evt.placeOrPartner}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        if (evt.costAmount > 0L) {
                                            Text(
                                                text = DateMoneyUtils.formatWon(evt.costAmount),
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (evt.type == HistoryEventType.SALE) {
                                                    Color(0xFF059669)
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                },
                                            )
                                        }
                                    }
                                }

                                if (evt.description.isNotBlank()) {
                                    Text(
                                        text = evt.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                if (evt.photoPaths.isNotEmpty()) {
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        evt.photoPaths.forEachIndexed { idx, p ->
                                            GearPhotoBox(
                                                photoPath = p,
                                                fallbackEmoji = "📷",
                                                modifier = Modifier
                                                    .size(64.dp)
                                                    .clickable {
                                                        viewerPhotos = evt.photoPaths
                                                        viewerInitialIndex = idx
                                                    },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(36.dp)) }
            }
        }
    }

    viewerPhotos?.let { list ->
        FullScreenPhotoViewerDialog(
            photoPaths = list,
            initialIndex = viewerInitialIndex,
            onDismiss = { viewerPhotos = null },
        )
    }

    eventDialogDefaultType?.let { defType ->
        HistoryEventEditorDialog(
            fixedGear = gear,
            defaultType = defType,
            onSave = { evt ->
                onAddEvent(evt)
                eventDialogDefaultType = null
            },
            onDismiss = { eventDialogDefaultType = null },
        )
    }

    editingEvent?.let { target ->
        HistoryEventEditorDialog(
            initialEvent = target,
            fixedGear = gear,
            defaultType = target.type,
            onSave = { evt ->
                onUpdateEvent(evt)
                editingEvent = null
            },
            onDismiss = { editingEvent = null },
        )
    }

    if (showMarkSoldDialog) {
        MarkSoldDialog(
            gear = gear,
            onConfirm = { date, price, store, memo ->
                onMarkSold(date, price, store, memo)
                showMarkSoldDialog = false
            },
            onDismiss = { showMarkSoldDialog = false },
        )
    }

    if (showAcquireDialog) {
        AcquireWishlistDialog(
            gear = gear,
            onConfirm = { date, price, store, cond ->
                onAcquireWishlist(date, price, store, cond)
                showAcquireDialog = false
            },
            onDismiss = { showAcquireDialog = false },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("장비를 삭제할까요?") },
            text = { Text("'${gear.name}' 장비와 연결된 모든 이력 기록이 함께 삭제됩니다. 방출한 장비라면 삭제 대신 '방출 처리'로 이력을 보존하는 것을 권장합니다.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteGear()
                    },
                ) {
                    Text("영구 삭제")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("취소")
                }
            },
        )
    }
}

@Composable
private fun SpecTable(
    rows: List<Pair<String, String>>,
) {
    val shape = RoundedCornerShape(12.dp)
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val headerBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .border(BorderStroke(1.dp, borderColor), shape),
    ) {
        rows.forEachIndexed { index, (label, value) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
            ) {
                Box(
                    modifier = Modifier
                        .weight(0.32f)
                        .fillMaxHeight()
                        .background(headerBg)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                VerticalDivider(
                    thickness = 1.dp,
                    color = borderColor,
                )
                Box(
                    modifier = Modifier
                        .weight(0.68f)
                        .fillMaxHeight()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodySmall,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            if (index < rows.lastIndex) {
                HorizontalDivider(thickness = 1.dp, color = borderColor)
            }
        }
    }
}

private fun formatSpecValueForTable(raw: String): String {
    val trimmed = raw.trim()
    return if (trimmed.contains(" / ")) {
        trimmed.split(" / ")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    } else {
        trimmed
    }
}

@Composable
private fun MetricRow(
    label: String,
    value: String,
    bold: Boolean = false,
    highlightColor: Color? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            color = highlightColor ?: MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun MiniStatBox(
    title: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                RoundedCornerShape(12.dp),
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold,
        )
        Text(
            text = sub,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}
