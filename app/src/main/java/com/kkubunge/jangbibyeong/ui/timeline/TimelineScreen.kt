package com.kkubunge.jangbibyeong.ui.timeline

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
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kkubunge.jangbibyeong.model.GearHistoryEvent
import com.kkubunge.jangbibyeong.model.GearItem
import com.kkubunge.jangbibyeong.model.HistoryEventType
import com.kkubunge.jangbibyeong.model.HobbyCategory
import com.kkubunge.jangbibyeong.ui.components.FullScreenPhotoViewerDialog
import com.kkubunge.jangbibyeong.ui.components.GearPhotoBox
import com.kkubunge.jangbibyeong.util.DateMoneyUtils

@Composable
fun TimelineScreen(
    categories: List<HobbyCategory>,
    gears: List<GearItem>,
    events: List<GearHistoryEvent>,
    onSelectGear: (GearItem) -> Unit,
    onAddEventClick: () -> Unit,
) {
    var selectedType by rememberSaveable { mutableStateOf<HistoryEventType?>(null) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    var viewerPhotos by remember { mutableStateOf<List<String>?>(null) }
    var viewerIndex by remember { mutableIntStateOf(0) }

    val gearMap = remember(gears) { gears.associateBy { it.id } }
    val categoryMap = remember(categories) { categories.associateBy { it.id } }

    val filteredEvents = remember(events, selectedType, searchQuery, gearMap) {
        val q = searchQuery.trim().lowercase()
        events
            .filter { evt ->
                val typeOk = selectedType == null || evt.type == selectedType
                val gear = gearMap[evt.gearId]
                val queryOk = if (q.isEmpty()) {
                    true
                } else {
                    evt.title.lowercase().contains(q) ||
                        evt.description.lowercase().contains(q) ||
                        evt.placeOrPartner.lowercase().contains(q) ||
                        (gear?.name?.lowercase()?.contains(q) == true) ||
                        (gear?.brand?.lowercase()?.contains(q) == true)
                }
                typeOk && queryOk
            }
            .sortedWith(
                compareByDescending<GearHistoryEvent> { it.date }
                    .thenByDescending { it.createdAt },
            )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "통합 장비 이력 타임라인",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        text = "총 ${events.size}건의 영입 · 출격 · 정비 · 방출 기록",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (gears.isNotEmpty()) {
                    FilledTonalButton(onClick = onAddEventClick) {
                        Icon(imageVector = Icons.Default.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("이력 기록")
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("이력 내용 · 출격 장소 · 장비명 검색") },
                singleLine = true,
                leadingIcon = { Icon(imageVector = Icons.Default.Search, contentDescription = null) },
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

        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = selectedType == null,
                    onClick = { selectedType = null },
                    label = { Text("전체 (${events.size})") },
                )
                HistoryEventType.entries.forEach { t ->
                    val cnt = events.count { it.type == t }
                    FilterChip(
                        selected = selectedType == t,
                        onClick = { selectedType = if (selectedType == t) null else t },
                        label = {
                            Text(if (cnt > 0) "${t.emoji} ${t.label} ($cnt)" else "${t.emoji} ${t.label}")
                        },
                    )
                }
            }
        }

        if (filteredEvents.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "표시할 장비 이력이 없습니다.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(filteredEvents, key = { it.id }) { evt ->
                val gear = gearMap[evt.gearId]
                val cat = gear?.let { categoryMap[it.categoryId] }

                ElevatedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = gear != null) { gear?.let(onSelectGear) },
                    shape = RoundedCornerShape(16.dp),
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

                        if (gear != null) {
                            Text(
                                text = "${cat?.emoji ?: "🧰"} ${if (gear.brand.isNotBlank()) "[${gear.brand}] " else ""}${gear.name}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Text(
                            text = evt.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )

                        if (evt.placeOrPartner.isNotBlank() || evt.costAmount > 0L) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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
                                                viewerIndex = idx
                                            },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(64.dp)) }
    }

    viewerPhotos?.let { list ->
        FullScreenPhotoViewerDialog(
            photoPaths = list,
            initialIndex = viewerIndex,
            onDismiss = { viewerPhotos = null },
        )
    }
}
