package com.kkubunge.jangbibyeong.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.kkubunge.jangbibyeong.ai.GearSpecSearchService
import com.kkubunge.jangbibyeong.data.GearRepository
import com.kkubunge.jangbibyeong.model.GearItem
import com.kkubunge.jangbibyeong.model.HistoryEventType
import com.kkubunge.jangbibyeong.ui.detail.GearDetailOverlay
import com.kkubunge.jangbibyeong.ui.editor.GearEditorDialog
import com.kkubunge.jangbibyeong.ui.editor.HistoryEventEditorDialog
import com.kkubunge.jangbibyeong.ui.settings.SettingsScreen
import com.kkubunge.jangbibyeong.ui.stats.StatsScreen
import com.kkubunge.jangbibyeong.ui.theme.JangBiByeongTheme
import com.kkubunge.jangbibyeong.ui.timeline.TimelineScreen
import com.kkubunge.jangbibyeong.ui.vault.VaultScreen
import com.kkubunge.jangbibyeong.update.AppUpdater
import com.kkubunge.jangbibyeong.update.UpdateUiState
import kotlinx.coroutines.launch

private enum class MainTab(
    val label: String,
    val icon: ImageVector,
) {
    VAULT("장비함", Icons.Default.Inventory2),
    TIMELINE("이력", Icons.Default.History),
    STATS("리포트", Icons.Default.Analytics),
    SETTINGS("설정", Icons.Default.Settings),
}

@Composable
fun JangBiByeongApp(
    repository: GearRepository,
    updater: AppUpdater,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val aiService = remember { GearSpecSearchService() }

    val snapshot by repository.snapshot.collectAsState()
    val updateState by updater.state.collectAsState()

    var currentTab by rememberSaveable { mutableStateOf(MainTab.VAULT) }
    var selectedGearId by rememberSaveable { mutableStateOf<String?>(null) }

    var showNewGearEditor by remember { mutableStateOf(false) }
    var editingGear by remember { mutableStateOf<GearItem?>(null) }
    var showGlobalEventEditor by remember { mutableStateOf(false) }

    val hasAvailableUpdate = updateState is UpdateUiState.UpdateAvailable

    JangBiByeongTheme(themeMode = snapshot.settings.themeMode) {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                floatingActionButton = {
                    if (currentTab == MainTab.VAULT) {
                        FloatingActionButton(onClick = { showNewGearEditor = true }) {
                            Icon(imageVector = Icons.Default.Add, contentDescription = "장비 등록")
                        }
                    }
                },
                bottomBar = {
                    NavigationBar {
                        MainTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = currentTab == tab,
                                onClick = { currentTab = tab },
                                icon = {
                                    if (tab == MainTab.SETTINGS && hasAvailableUpdate) {
                                        BadgedBox(badge = { Badge() }) {
                                            Icon(imageVector = tab.icon, contentDescription = tab.label)
                                        }
                                    } else {
                                        Icon(imageVector = tab.icon, contentDescription = tab.label)
                                    }
                                },
                                label = { Text(tab.label) },
                            )
                        }
                    }
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    when (currentTab) {
                        MainTab.VAULT -> VaultScreen(
                            categories = snapshot.categories,
                            gears = snapshot.gears,
                            events = snapshot.events,
                            updateState = updateState,
                            skippedVersionCode = snapshot.settings.skippedUpdateVersionCode,
                            onStartUpdate = { info -> updater.startDownloadAndInstall(info) },
                            onRetryInstall = { info, path -> updater.triggerInstallAgain(info, path) },
                            onOpenPermissionSettings = { updater.openUnknownSourcesSettings(context) },
                            onSkipVersion = { code ->
                                scope.launch {
                                    repository.updateSettings { it.copy(skippedUpdateVersionCode = code) }
                                }
                            },
                            onSelectGear = { gear -> selectedGearId = gear.id },
                            onAddGearClick = { showNewGearEditor = true },
                            onQuickUsageClick = { gear ->
                                scope.launch {
                                    repository.recordQuickUsage(gear.id)
                                    snackbarHostState.showSnackbar("'${gear.name}' 출격 +1회 기록 완료!")
                                }
                            },
                            onLoadSampleData = {
                                scope.launch {
                                    repository.loadSampleData()
                                    snackbarHostState.showSnackbar("샘플 장비 데이터를 불러왔습니다.")
                                }
                            },
                        )

                        MainTab.TIMELINE -> TimelineScreen(
                            categories = snapshot.categories,
                            gears = snapshot.gears,
                            events = snapshot.events,
                            onSelectGear = { gear -> selectedGearId = gear.id },
                            onAddEventClick = { showGlobalEventEditor = true },
                        )

                        MainTab.STATS -> StatsScreen(
                            categories = snapshot.categories,
                            gears = snapshot.gears,
                            events = snapshot.events,
                            onSelectGear = { gear -> selectedGearId = gear.id },
                        )

                        MainTab.SETTINGS -> SettingsScreen(
                            settings = snapshot.settings,
                            categories = snapshot.categories,
                            gearsCount = snapshot.gears.size,
                            updateState = updateState,
                            onCheckUpdate = { updater.checkForUpdate(silentIfUpToDate = false) },
                            onStartUpdate = { info -> updater.startDownloadAndInstall(info) },
                            onRetryInstall = { info, path -> updater.triggerInstallAgain(info, path) },
                            onOpenPermissionSettings = { updater.openUnknownSourcesSettings(context) },
                            onUpdateSettings = { transform ->
                                scope.launch { repository.updateSettings(transform) }
                            },
                            onBatchTranslateGearsToKorean = {
                                runCatching {
                                    val targets = snapshot.gears.filter { g ->
                                        val nameHasEnglishOnly = g.name.any { it in 'A'..'Z' || it in 'a'..'z' } &&
                                            g.name.none { it in '\uAC00'..'\uD7A3' }
                                        val brandHasEnglishOnly = g.brand.any { it in 'A'..'Z' || it in 'a'..'z' } &&
                                            g.brand.none { it in '\uAC00'..'\uD7A3' }
                                        nameHasEnglishOnly || brandHasEnglishOnly
                                    }
                                    var updatedCount = 0
                                    for (gear in targets) {
                                        val res = aiService.translateGearNameToKorean(
                                            gearName = gear.name,
                                            brandName = gear.brand,
                                            apiKey = snapshot.settings.geminiApiKey,
                                        )
                                        res.getOrNull()?.let { (koName, koBrand) ->
                                            if (koName != gear.name || koBrand != gear.brand) {
                                                repository.updateGear(
                                                    gear.copy(
                                                        name = koName.ifBlank { gear.name },
                                                        brand = koBrand.ifBlank { gear.brand },
                                                    ),
                                                )
                                                updatedCount++
                                            }
                                        }
                                    }
                                    updatedCount
                                }
                            },
                            onAddCategory = { name, emoji ->
                                scope.launch { repository.addCategory(name, emoji) }
                            },
                            onDeleteCategory = { id ->
                                scope.launch { repository.deleteCategory(id) }
                            },
                            onExportBackup = { out -> repository.exportBackupZip(out) },
                            onImportBackup = { input -> repository.importBackupZip(input) },
                            onLoadSampleData = {
                                scope.launch { repository.loadSampleData() }
                            },
                            onClearAllData = {
                                scope.launch { repository.clearAllData() }
                            },
                            onShowMessage = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            },
                        )
                    }
                }
            }

            // 장비 상세 오버레이
            val activeDetailGear = selectedGearId?.let { id -> snapshot.gears.find { it.id == id } }
            if (activeDetailGear != null) {
                val cat = snapshot.categories.find { it.id == activeDetailGear.categoryId }
                GearDetailOverlay(
                    gear = activeDetailGear,
                    category = cat,
                    events = snapshot.events,
                    onBack = { selectedGearId = null },
                    onEditGear = { editingGear = activeDetailGear },
                    onDeleteGear = {
                        val targetId = activeDetailGear.id
                        selectedGearId = null
                        scope.launch {
                            repository.deleteGear(targetId)
                            snackbarHostState.showSnackbar("장비가 삭제되었습니다.")
                        }
                    },
                    onAddEvent = { evt ->
                        scope.launch {
                            repository.addEvent(evt)
                            snackbarHostState.showSnackbar("이력이 추가되었습니다.")
                        }
                    },
                    onUpdateEvent = { evt ->
                        scope.launch { repository.updateEvent(evt) }
                    },
                    onDeleteEvent = { evtId ->
                        scope.launch { repository.deleteEvent(evtId) }
                    },
                    onMarkSold = { date, price, store, memo ->
                        scope.launch {
                            repository.markGearAsSold(activeDetailGear.id, date, price, store, memo)
                            snackbarHostState.showSnackbar("'${activeDetailGear.name}' 방출 완료 처리되었습니다.")
                        }
                    },
                    onAcquireWishlist = { date, price, store, cond ->
                        scope.launch {
                            repository.acquireFromWishlist(activeDetailGear.id, date, price, store, cond)
                            snackbarHostState.showSnackbar("축하합니다! '${activeDetailGear.name}' 영입 완료!")
                        }
                    },
                )
            }

            if (showNewGearEditor) {
                GearEditorDialog(
                    initialGear = null,
                    categories = snapshot.categories,
                    geminiApiKey = snapshot.settings.geminiApiKey,
                    preferKoreanNames = snapshot.settings.preferKoreanGearNames,
                    onSaveApiKey = { newKey ->
                        scope.launch {
                            repository.updateSettings { it.copy(geminiApiKey = newKey) }
                        }
                    },
                    onSave = { item ->
                        showNewGearEditor = false
                        scope.launch {
                            val saved = repository.addGear(item)
                            selectedGearId = saved.id
                            snackbarHostState.showSnackbar("'${saved.name}' 장비가 등록되었습니다.")
                        }
                    },
                    onDismiss = { showNewGearEditor = false },
                )
            }

            editingGear?.let { target ->
                GearEditorDialog(
                    initialGear = target,
                    categories = snapshot.categories,
                    geminiApiKey = snapshot.settings.geminiApiKey,
                    preferKoreanNames = snapshot.settings.preferKoreanGearNames,
                    onSaveApiKey = { newKey ->
                        scope.launch {
                            repository.updateSettings { it.copy(geminiApiKey = newKey) }
                        }
                    },
                    onSave = { updated ->
                        editingGear = null
                        scope.launch {
                            repository.updateGear(updated)
                            snackbarHostState.showSnackbar("장비 정보가 수정되었습니다.")
                        }
                    },
                    onDismiss = { editingGear = null },
                )
            }

            if (showGlobalEventEditor && snapshot.gears.isNotEmpty()) {
                HistoryEventEditorDialog(
                    selectableGears = snapshot.gears,
                    defaultType = HistoryEventType.USAGE,
                    onSave = { evt ->
                        showGlobalEventEditor = false
                        scope.launch {
                            repository.addEvent(evt)
                            snackbarHostState.showSnackbar("이력이 기록되었습니다.")
                        }
                    },
                    onDismiss = { showGlobalEventEditor = false },
                )
            }
        }
    }
}
