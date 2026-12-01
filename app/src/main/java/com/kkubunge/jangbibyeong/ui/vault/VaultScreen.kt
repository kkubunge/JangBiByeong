package com.kkubunge.jangbibyeong.ui.vault

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kkubunge.jangbibyeong.ai.GearSpecSearchService
import com.kkubunge.jangbibyeong.domain.GearAnalytics
import com.kkubunge.jangbibyeong.model.GearHistoryEvent
import com.kkubunge.jangbibyeong.model.GearItem
import com.kkubunge.jangbibyeong.model.GearStatus
import com.kkubunge.jangbibyeong.model.HobbyCategory
import com.kkubunge.jangbibyeong.ui.components.GearPhotoBox
import com.kkubunge.jangbibyeong.ui.components.StatusBadge
import com.kkubunge.jangbibyeong.ui.components.UpdateBannerCard
import com.kkubunge.jangbibyeong.update.RemoteVersionInfo
import com.kkubunge.jangbibyeong.update.UpdateUiState
import com.kkubunge.jangbibyeong.util.DateMoneyUtils

private enum class StatusFilterGroup(val label: String) {
    OWNED("보유 중"),
    ALL("전체"),
    WISHLIST("위시"),
    SOLD("방출됨"),
    REPAIR_LOAN("수리·대여"),
}

private enum class GearSortOption(val label: String) {
    RECENT("최근 영입순"),
    PRICE_DESC("금액 높은순"),
    USAGE_DESC("출격 많은순"),
    NAME_ASC("이름순"),
}

@Composable
fun VaultScreen(
    categories: List<HobbyCategory>,
    gears: List<GearItem>,
    events: List<GearHistoryEvent>,
    updateState: UpdateUiState,
    skippedVersionCode: Int,
    onStartUpdate: (RemoteVersionInfo) -> Unit,
    onRetryInstall: (RemoteVersionInfo, String) -> Unit,
    onOpenPermissionSettings: () -> Unit,
    onSkipVersion: (Int) -> Unit,
    onSelectGear: (GearItem) -> Unit,
    onAddGearClick: () -> Unit,
    onQuickUsageClick: (GearItem) -> Unit,
    onLoadSampleData: () -> Unit,
) {
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategoryId by rememberSaveable { mutableStateOf("ALL") }
    var statusFilter by rememberSaveable { mutableStateOf(StatusFilterGroup.OWNED) }
    var sortOption by rememberSaveable { mutableStateOf(GearSortOption.RECENT) }

    val categoryMap = remember(categories) { categories.associateBy { it.id } }
    val eventsByGear = remember(events) { events.groupBy { it.gearId } }
    val metricsMap = remember(gears, eventsByGear) {
        gears.associate { g ->
            g.id to GearAnalytics.computeGearMetrics(g, eventsByGear[g.id].orEmpty())
        }
    }

    val portfolio = remember(categories, gears, events) {
        GearAnalytics.buildPortfolioSummary(categories, gears, events)
    }

    val filteredGears = remember(
        gears,
        searchQuery,
        selectedCategoryId,
        statusFilter,
        sortOption,
        metricsMap,
    ) {
        val q = searchQuery.trim().lowercase()
        gears
            .filter { g ->
                val catOk = selectedCategoryId == "ALL" || g.categoryId == selectedCategoryId
                val statusOk = when (statusFilter) {
                    StatusFilterGroup.OWNED -> g.status.isOwnedNow
                    StatusFilterGroup.ALL -> true
                    StatusFilterGroup.WISHLIST -> g.status == GearStatus.WISHLIST
                    StatusFilterGroup.SOLD -> g.status == GearStatus.SOLD
                    StatusFilterGroup.REPAIR_LOAN ->
                        g.status == GearStatus.MAINTENANCE || g.status == GearStatus.LOANED
                }
                val queryOk = if (q.isEmpty()) {
                    true
                } else {
                    g.name.lowercase().contains(q) ||
                        g.brand.lowercase().contains(q) ||
                        g.nickname.lowercase().contains(q) ||
                        g.subCategory.lowercase().contains(q) ||
                        g.memo.lowercase().contains(q) ||
                        g.serialNumber.lowercase().contains(q)
                }
                catOk && statusOk && queryOk
            }
            .let { list ->
                when (sortOption) {
                    GearSortOption.RECENT -> list.sortedWith(
                        compareByDescending<GearItem> { it.purchaseDate }
                            .thenByDescending { it.updatedAt },
                    )
                    GearSortOption.PRICE_DESC -> list.sortedByDescending {
                        metricsMap[it.id]?.totalInvested ?: it.purchasePrice
                    }
                    GearSortOption.USAGE_DESC -> list.sortedByDescending {
                        metricsMap[it.id]?.usageCount ?: 0
                    }
                    GearSortOption.NAME_ASC -> list.sortedBy { it.name }
                }
            }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 인앱 업데이트 알림 배너
        item {
            UpdateBannerCard(
                updateState = updateState,
                skippedVersionCode = skippedVersionCode,
                onStartUpdate = onStartUpdate,
                onRetryInstall = onRetryInstall,
                onOpenPermissionSettings = onOpenPermissionSettings,
                onSkipVersion = onSkipVersion,
            )
        }

        // 상단 요약 헤더 카드
        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = "내 취미 장비 볼트",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = DateMoneyUtils.formatWon(portfolio.currentOwnedInvested),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                        FilledTonalButton(onClick = onAddGearClick) {
                            Icon(imageVector = Icons.Default.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("장비 등록")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SummaryChip("보유 장비", "${portfolio.ownedCount}점")
                        SummaryChip("누적 출격", "${portfolio.totalUsageCount}회")
                        SummaryChip("방출 완료", "${portfolio.soldCount}점")
                        SummaryChip("영입 위시", "${portfolio.wishlistCount}점")
                    }
                }
            }
        }

        // 검색창
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("장비명 · 브랜드 · 애칭 · 시리얼 검색") },
                singleLine = true,
                leadingIcon = {
                    Icon(imageVector = Icons.Default.Search, contentDescription = null)
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(imageVector = Icons.Default.Clear, contentDescription = "지우기")
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // 취미 카테고리 필터
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = selectedCategoryId == "ALL",
                    onClick = { selectedCategoryId = "ALL" },
                    label = { Text("전체 취미 (${gears.size})") },
                )
                categories.forEach { cat ->
                    val count = gears.count { it.categoryId == cat.id }
                    FilterChip(
                        selected = selectedCategoryId == cat.id,
                        onClick = { selectedCategoryId = cat.id },
                        label = {
                            Text(
                                if (count > 0) "${cat.emoji} ${cat.name} ($count)"
                                else "${cat.emoji} ${cat.name}",
                            )
                        },
                    )
                }
            }
        }

        // 상태 필터 & 정렬
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusFilterGroup.entries.forEach { group ->
                    FilterChip(
                        selected = statusFilter == group,
                        onClick = { statusFilter = group },
                        label = { Text(group.label) },
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                GearSortOption.entries.forEach { opt ->
                    FilterChip(
                        selected = sortOption == opt,
                        onClick = { sortOption = opt },
                        label = { Text("⇅ ${opt.label}") },
                    )
                }
            }
        }

        if (gears.isEmpty()) {
            item {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "🧰",
                            style = MaterialTheme.typography.displayMedium,
                        )
                        Text(
                            text = "첫 취미 장비를 등록해 보세요",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "구매일·가격·시리얼·보증기간부터 출격 횟수, 정비·튜닝 내역, 방출 감가상각까지 한곳에서 관리합니다.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = onAddGearClick) {
                                Text("+ 첫 장비 등록")
                            }
                            OutlinedButton(onClick = onLoadSampleData) {
                                Text("샘플 장비 불러오기")
                            }
                        }
                    }
                }
            }
        } else if (filteredGears.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "조건에 맞는 장비가 없습니다.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(filteredGears, key = { it.id }) { gear ->
                val cat = categoryMap[gear.categoryId]
                val m = metricsMap[gear.id]
                ElevatedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectGear(gear) },
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GearPhotoBox(
                            photoPath = gear.photoPaths.firstOrNull(),
                            fallbackEmoji = cat?.emoji ?: "🧰",
                            modifier = Modifier.size(80.dp),
                        )

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            // 1행: 상태 배지 + 카테고리
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                StatusBadge(gear.status)
                                Text(
                                    text = listOfNotNull(
                                        cat?.name,
                                        gear.subCategory.takeIf { it.isNotBlank() },
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            // 2행: 나라(국기 이모지) + 브랜드
                            val countryFlag = GearSpecSearchService.extractCountryFlagEmoji(
                                GearSpecSearchService.findBrandCountry(gear.specs),
                            )
                            val brandLine = listOfNotNull(
                                countryFlag.takeIf { it.isNotBlank() },
                                gear.brand.takeIf { it.isNotBlank() },
                            ).joinToString(" ")
                            if (brandLine.isNotBlank()) {
                                Text(
                                    text = brandLine,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            // 3행: 장비명 (브랜드보다 크고 두껍게)
                            Text(
                                text = gear.name,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 17.sp,
                                    lineHeight = 22.sp,
                                ),
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )

                            // 4행: 출격 횟수(또는 위시 예산) + 맨 오른쪽 [+1 출격] 버튼
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (gear.status == GearStatus.WISHLIST) {
                                    Text(
                                        text = "목표 예산: ${DateMoneyUtils.formatWon(gear.targetPrice)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                    )
                                } else {
                                    val usage = m?.usageCount ?: 0
                                    Text(
                                        text = "🏕️ 출격 ${usage}회",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }

                                if (gear.status.isOwnedNow) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.clickable { onQuickUsageClick(gear) },
                                    ) {
                                        Text(
                                            text = "+1 출격",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(64.dp)) }
    }
}

@Composable
private fun SummaryChip(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
    }
}
