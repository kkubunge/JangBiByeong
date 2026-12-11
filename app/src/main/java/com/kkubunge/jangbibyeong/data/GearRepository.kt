package com.kkubunge.jangbibyeong.data

import android.content.Context
import com.kkubunge.jangbibyeong.model.AppSettings
import com.kkubunge.jangbibyeong.model.GearDatabaseSnapshot
import com.kkubunge.jangbibyeong.model.GearHistoryEvent
import com.kkubunge.jangbibyeong.model.GearItem
import com.kkubunge.jangbibyeong.model.GearStatus
import com.kkubunge.jangbibyeong.model.HistoryEventType
import com.kkubunge.jangbibyeong.model.HobbyCategory
import com.kkubunge.jangbibyeong.model.PurchaseCondition
import com.kkubunge.jangbibyeong.model.SpecEntry
import com.kkubunge.jangbibyeong.util.DateMoneyUtils
import com.kkubunge.jangbibyeong.util.PhotoStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class GearRepository(private val appContext: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val dbFile = File(appContext.filesDir, "jangbibyeong_db.json")
    private val writeMutex = Mutex()

    private val _snapshot = MutableStateFlow(loadInitialSnapshot())
    val snapshot: StateFlow<GearDatabaseSnapshot> = _snapshot.asStateFlow()

    private fun loadInitialSnapshot(): GearDatabaseSnapshot {
        if (!dbFile.exists()) {
            return GearDatabaseSnapshot(categories = HobbyCategory.defaults())
        }
        return try {
            val raw = dbFile.readText(Charsets.UTF_8)
            val loaded = json.decodeFromString<GearDatabaseSnapshot>(raw)
            if (loaded.categories.isEmpty()) {
                loaded.copy(categories = HobbyCategory.defaults())
            } else {
                loaded
            }
        } catch (_: Exception) {
            GearDatabaseSnapshot(categories = HobbyCategory.defaults())
        }
    }

    private suspend fun updateAndPersist(transform: (GearDatabaseSnapshot) -> GearDatabaseSnapshot) {
        writeMutex.withLock {
            val next = transform(_snapshot.value)
            _snapshot.value = next
            withContext(Dispatchers.IO) {
                val tmp = File(appContext.filesDir, "jangbibyeong_db.json.tmp")
                tmp.writeText(json.encodeToString(next), Charsets.UTF_8)
                if (!tmp.renameTo(dbFile)) {
                    tmp.copyTo(dbFile, overwrite = true)
                    tmp.delete()
                }
            }
        }
    }

    suspend fun addGear(item: GearItem, autoCreatePurchaseLog: Boolean = true): GearItem {
        val now = System.currentTimeMillis()
        val assignedId = item.id.ifBlank { newId("gear") }
        val normalized = item.copy(
            id = assignedId,
            createdAt = if (item.createdAt > 0L) item.createdAt else now,
            updatedAt = now,
        )

        val autoEvents = mutableListOf<GearHistoryEvent>()
        if (autoCreatePurchaseLog && normalized.status != GearStatus.WISHLIST) {
            autoEvents += GearHistoryEvent(
                id = newId("evt"),
                gearId = assignedId,
                type = HistoryEventType.PURCHASE,
                date = DateMoneyUtils.normalizeStoredDate(normalized.purchaseDate),
                title = "${normalized.name} 영입 (${normalized.purchaseCondition.label})",
                description = buildString {
                    if (normalized.purchaseStore.isNotBlank()) append("구매처: ${normalized.purchaseStore}")
                    if (normalized.memo.isNotBlank()) {
                        if (isNotEmpty()) append(" · ")
                        append(normalized.memo)
                    }
                },
                costAmount = normalized.purchasePrice,
                placeOrPartner = normalized.purchaseStore,
                createdAt = now,
            )
        }
        if (autoCreatePurchaseLog && normalized.status == GearStatus.SOLD && normalized.soldDate.isNotBlank()) {
            autoEvents += GearHistoryEvent(
                id = newId("evt"),
                gearId = assignedId,
                type = HistoryEventType.SALE,
                date = normalized.soldDate,
                title = "${normalized.name} 방출 완료",
                description = if (normalized.soldStore.isNotBlank()) "거래처: ${normalized.soldStore}" else "",
                costAmount = normalized.soldPrice,
                placeOrPartner = normalized.soldStore,
                createdAt = now + 1,
            )
        }

        updateAndPersist { cur ->
            cur.copy(
                gears = listOf(normalized) + cur.gears,
                events = autoEvents + cur.events,
            )
        }
        return normalized
    }

    suspend fun updateGear(updated: GearItem) {
        val now = System.currentTimeMillis()
        var removedPhotos = emptySet<String>()
        var stillReferenced = emptySet<String>()

        updateAndPersist { cur ->
            val old = cur.gears.find { it.id == updated.id }
            val nextUpdated = updated.copy(updatedAt = now)
            val nextGears = cur.gears.map {
                if (it.id == updated.id) nextUpdated else it
            }
            val nextEvents = syncEventsFromGearUpdate(
                oldGear = old,
                updatedGear = nextUpdated,
                events = cur.events,
                now = now,
                idGenerator = { newId("evt") },
            )
            if (old != null) {
                removedPhotos = old.photoPaths.toSet() - updated.photoPaths.toSet()
                stillReferenced = collectReferencedPhotos(nextGears, nextEvents)
            }
            cur.copy(gears = nextGears, events = nextEvents)
        }

        removedPhotos.forEach { photo ->
            PhotoStorage.deletePhotoIfUnused(appContext, photo, stillReferenced)
        }
    }

    suspend fun deleteGear(gearId: String) {
        var photosToClean = emptySet<String>()
        var stillReferenced = emptySet<String>()

        updateAndPersist { cur ->
            val targetGear = cur.gears.find { it.id == gearId }
            val targetEvents = cur.events.filter { it.gearId == gearId }
            val nextGears = cur.gears.filterNot { it.id == gearId }
            val nextEvents = cur.events.filterNot { it.gearId == gearId }

            photosToClean = buildSet {
                targetGear?.photoPaths?.let(::addAll)
                targetEvents.forEach { addAll(it.photoPaths) }
            }
            stillReferenced = collectReferencedPhotos(nextGears, nextEvents)
            cur.copy(gears = nextGears, events = nextEvents)
        }

        photosToClean.forEach { photo ->
            PhotoStorage.deletePhotoIfUnused(appContext, photo, stillReferenced)
        }
    }

    suspend fun recordQuickUsage(
        gearId: String,
        date: String = DateMoneyUtils.todayString(),
        title: String = "실사용 · 출격 기록",
        place: String = "",
        memo: String = "",
    ) {
        val now = System.currentTimeMillis()
        val event = GearHistoryEvent(
            id = newId("evt"),
            gearId = gearId,
            type = HistoryEventType.USAGE,
            date = date,
            title = title.ifBlank { "실사용 · 출격 기록" },
            description = memo,
            placeOrPartner = place,
            createdAt = now,
        )
        updateAndPersist { cur ->
            cur.copy(
                gears = cur.gears.map { if (it.id == gearId) it.copy(updatedAt = now) else it },
                events = listOf(event) + cur.events,
            )
        }
    }

    suspend fun markGearAsSold(
        gearId: String,
        soldDate: String,
        soldPrice: Long,
        soldStore: String,
        memo: String,
    ) {
        val now = System.currentTimeMillis()
        updateAndPersist { cur ->
            val target = cur.gears.find { it.id == gearId } ?: return@updateAndPersist cur
            val updatedGear = target.copy(
                status = GearStatus.SOLD,
                soldDate = soldDate,
                soldPrice = soldPrice,
                soldStore = soldStore,
                updatedAt = now,
            )
            val saleEvent = GearHistoryEvent(
                id = newId("evt"),
                gearId = gearId,
                type = HistoryEventType.SALE,
                date = soldDate,
                title = "${target.name} 방출 완료",
                description = memo,
                costAmount = soldPrice,
                placeOrPartner = soldStore,
                createdAt = now,
            )
            cur.copy(
                gears = cur.gears.map { if (it.id == gearId) updatedGear else it },
                events = listOf(saleEvent) + cur.events,
            )
        }
    }

    suspend fun acquireFromWishlist(
        gearId: String,
        purchaseDate: String,
        purchasePrice: Long,
        purchaseStore: String,
        condition: PurchaseCondition,
    ) {
        val now = System.currentTimeMillis()
        updateAndPersist { cur ->
            val target = cur.gears.find { it.id == gearId } ?: return@updateAndPersist cur
            val updatedGear = target.copy(
                status = GearStatus.ACTIVE,
                purchaseDate = purchaseDate,
                purchasePrice = purchasePrice,
                purchaseStore = purchaseStore,
                purchaseCondition = condition,
                updatedAt = now,
            )
            val purchaseEvent = GearHistoryEvent(
                id = newId("evt"),
                gearId = gearId,
                type = HistoryEventType.PURCHASE,
                date = purchaseDate,
                title = "위시 달성! ${target.name} 영입 (${condition.label})",
                description = if (purchaseStore.isNotBlank()) "구매처: $purchaseStore" else "",
                costAmount = purchasePrice,
                placeOrPartner = purchaseStore,
                createdAt = now,
            )
            cur.copy(
                gears = cur.gears.map { if (it.id == gearId) updatedGear else it },
                events = listOf(purchaseEvent) + cur.events,
            )
        }
    }

    suspend fun addEvent(event: GearHistoryEvent) {
        val now = System.currentTimeMillis()
        val normalized = event.copy(
            id = event.id.ifBlank { newId("evt") },
            createdAt = if (event.createdAt > 0L) event.createdAt else now,
        )
        updateAndPersist { cur ->
            val nextGears = syncGearsFromEventChange(
                event = normalized,
                gears = cur.gears,
                now = now,
            )
            cur.copy(
                gears = nextGears,
                events = listOf(normalized) + cur.events,
            )
        }
    }

    suspend fun updateEvent(updated: GearHistoryEvent) {
        val now = System.currentTimeMillis()
        var removedPhotos = emptySet<String>()
        var stillReferenced = emptySet<String>()

        updateAndPersist { cur ->
            val old = cur.events.find { it.id == updated.id }
            val nextEvents = cur.events.map { if (it.id == updated.id) updated else it }
            val nextGears = syncGearsFromEventChange(
                event = updated,
                gears = cur.gears,
                now = now,
            )
            if (old != null) {
                removedPhotos = old.photoPaths.toSet() - updated.photoPaths.toSet()
                stillReferenced = collectReferencedPhotos(nextGears, nextEvents)
            }
            cur.copy(gears = nextGears, events = nextEvents)
        }

        removedPhotos.forEach { photo ->
            PhotoStorage.deletePhotoIfUnused(appContext, photo, stillReferenced)
        }
    }

    suspend fun deleteEvent(eventId: String) {
        var removedPhotos = emptySet<String>()
        var stillReferenced = emptySet<String>()

        updateAndPersist { cur ->
            val old = cur.events.find { it.id == eventId }
            val nextEvents = cur.events.filterNot { it.id == eventId }
            if (old != null) {
                removedPhotos = old.photoPaths.toSet()
                stillReferenced = collectReferencedPhotos(cur.gears, nextEvents)
            }
            cur.copy(events = nextEvents)
        }

        removedPhotos.forEach { photo ->
            PhotoStorage.deletePhotoIfUnused(appContext, photo, stillReferenced)
        }
    }

    suspend fun addCategory(name: String, emoji: String) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        val cleanEmoji = emoji.trim().ifBlank { "🧰" }
        updateAndPersist { cur ->
            val maxOrder = cur.categories.maxOfOrNull { it.sortOrder } ?: 0
            val newCat = HobbyCategory(
                id = newId("cat"),
                name = cleanName,
                emoji = cleanEmoji,
                sortOrder = maxOrder + 1,
            )
            cur.copy(categories = cur.categories + newCat)
        }
    }

    suspend fun deleteCategory(categoryId: String) {
        if (categoryId == "etc") return
        updateAndPersist { cur ->
            val hasFallback = cur.categories.any { it.id == "etc" }
            val nextCategories = cur.categories.filterNot { it.id == categoryId }.let { list ->
                if (!hasFallback) list + HobbyCategory("etc", "기타 취미", "🧰", 999) else list
            }
            val nextGears = cur.gears.map {
                if (it.categoryId == categoryId) it.copy(categoryId = "etc") else it
            }
            cur.copy(categories = nextCategories, gears = nextGears)
        }
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        updateAndPersist { cur ->
            cur.copy(settings = transform(cur.settings))
        }
    }

    suspend fun exportBackupZip(outputStream: OutputStream): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val current = _snapshot.value
            val jsonBytes = json.encodeToString(current).toByteArray(Charsets.UTF_8)
            val referencedPhotos = collectReferencedPhotos(current.gears, current.events)

            ZipOutputStream(BufferedOutputStream(outputStream)).use { zos ->
                zos.putNextEntry(ZipEntry("jangbibyeong_db.json"))
                zos.write(jsonBytes)
                zos.closeEntry()

                val buffer = ByteArray(8192)
                for (photoName in referencedPhotos) {
                    val file = PhotoStorage.resolvePhotoFile(appContext, photoName)
                    if (file.exists()) {
                        zos.putNextEntry(ZipEntry("gear_photos/${file.name}"))
                        file.inputStream().buffered().use { fis ->
                            var read: Int
                            while (fis.read(buffer).also { read = it } != -1) {
                                zos.write(buffer, 0, read)
                            }
                        }
                        zos.closeEntry()
                    }
                }
            }
            current.gears.size
        }
    }

    suspend fun importBackupZip(inputStream: InputStream): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            var importedSnapshot: GearDatabaseSnapshot? = null
            val buffer = ByteArray(8192)

            ZipInputStream(BufferedInputStream(inputStream)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val entryName = entry.name.replace('\\', '/')
                    if (!entry.isDirectory) {
                        when {
                            entryName == "jangbibyeong_db.json" -> {
                                val content = zis.readBytes().toString(Charsets.UTF_8)
                                importedSnapshot = json.decodeFromString<GearDatabaseSnapshot>(content)
                            }
                            entryName.startsWith("gear_photos/") -> {
                                val safeName = File(entryName).name
                                if (safeName.isNotBlank()) {
                                    val outFile = PhotoStorage.resolvePhotoFile(appContext, safeName)
                                    outFile.outputStream().buffered().use { fos ->
                                        var len: Int
                                        while (zis.read(buffer).also { len = it } != -1) {
                                            fos.write(buffer, 0, len)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            val validSnapshot = importedSnapshot
                ?: throw IllegalArgumentException("백업 파일에서 장비 데이터베이스를 찾을 수 없습니다.")

            PhotoStorage.clearMemoryCache()
            updateAndPersist {
                validSnapshot.copy(
                    categories = validSnapshot.categories.ifEmpty { HobbyCategory.defaults() },
                )
            }
            validSnapshot.gears.size
        }
    }

    suspend fun loadSampleData() {
        val now = System.currentTimeMillis()
        val g1 = GearItem(
            id = newId("gear"),
            categoryId = "camping",
            subCategory = "백패킹 텐트",
            name = "알락 2 (Allak 2)",
            brand = "힐레베르그 (Hilleberg)",
            nickname = "사계절 든든이",
            status = GearStatus.ACTIVE,
            purchaseCondition = PurchaseCondition.NEW,
            purchaseDate = "2025-10-15",
            purchasePrice = 1_890_000L,
            purchaseStore = "종로 아웃도어 공식매장",
            warrantyEndDate = "2027-10-15",
            serialNumber = "HB-ALK2-90841",
            rating = 5,
            specs = listOf(
                SpecEntry("브랜드 국가", "🇸🇪 스웨덴"),
                SpecEntry("색상", "샌드 (Sand)"),
                SpecEntry("패킹 무게", "3.3kg"),
                SpecEntry("수용 인원", "2인용"),
            ),
            memo = "강풍 능선 백패킹에서도 끄떡없는 주력 돔 텐트.",
            manualUsageOffset = 6,
            createdAt = now - 400_000L,
            updatedAt = now - 10_000L,
        )
        val g2 = GearItem(
            id = newId("gear"),
            categoryId = "camera",
            subCategory = "표준 줌렌즈",
            name = "FE 24-70mm F2.8 GM II",
            brand = "Sony",
            nickname = "금계륵2",
            status = GearStatus.ACTIVE,
            purchaseCondition = PurchaseCondition.LIKE_NEW,
            purchaseDate = "2026-03-10",
            purchasePrice = 2_180_000L,
            purchaseStore = "남대문 카메라샵",
            warrantyEndDate = "2027-03-10",
            serialNumber = "SN-4481920",
            rating = 5,
            specs = listOf(
                SpecEntry("브랜드 국가", "🇯🇵 일본"),
                SpecEntry("마운트", "Sony E-Mount"),
                SpecEntry("무게", "695g"),
                SpecEntry("필터 구경", "82mm"),
            ),
            memo = "가벼워진 무게 덕분에 여행·출사 때마다 무조건 챙기는 렌즈.",
            manualUsageOffset = 12,
            createdAt = now - 300_000L,
            updatedAt = now - 8_000L,
        )
        val g3 = GearItem(
            id = newId("gear"),
            categoryId = "coffee",
            subCategory = "전동 그라인더",
            name = "Niche Zero",
            brand = "Niche",
            nickname = "홈카페 일등공신",
            status = GearStatus.SOLD,
            purchaseCondition = PurchaseCondition.NEW,
            purchaseDate = "2024-11-20",
            purchasePrice = 980_000L,
            purchaseStore = "영국 직구",
            soldDate = "2026-08-05",
            soldPrice = 730_000L,
            soldStore = "당근마켓 직거래",
            rating = 4,
            specs = listOf(
                SpecEntry("브랜드 국가", "🇬🇧 영국"),
                SpecEntry("버 규격", "63mm 코니컬 버"),
                SpecEntry("색상", "퓨어 화이트"),
            ),
            memo = "플랫버 그라인더로 기변하면서 기분 좋게 방출.",
            manualUsageOffset = 180,
            createdAt = now - 200_000L,
            updatedAt = now - 5_000L,
        )
        val g4 = GearItem(
            id = newId("gear"),
            categoryId = "desk",
            subCategory = "커스텀 키보드",
            name = "Mode Envoy 65%",
            brand = "Mode Designs",
            nickname = "",
            status = GearStatus.WISHLIST,
            targetPrice = 420_000L,
            purchaseLink = "https://modedesigns.com",
            specs = listOf(
                SpecEntry("브랜드 국가", "🇺🇸 미국"),
                SpecEntry("배열", "65% 유선"),
                SpecEntry("하우징", "폴리카보네이트 / 월넛 포인트"),
            ),
            memo = "월넛 악센트 재입고 알림 대기 중!",
            createdAt = now - 100_000L,
            updatedAt = now - 2_000L,
        )

        val sampleEvents = listOf(
            GearHistoryEvent(
                id = newId("evt"),
                gearId = g1.id,
                type = HistoryEventType.PURCHASE,
                date = "2025-10-15",
                title = "알락 2 신품 영입",
                description = "풋프린트 포함 구매 완료",
                costAmount = 1_890_000L,
                placeOrPartner = "종로 아웃도어 공식매장",
                createdAt = now - 390_000L,
            ),
            GearHistoryEvent(
                id = newId("evt"),
                gearId = g1.id,
                type = HistoryEventType.UPGRADE,
                date = "2025-11-02",
                title = "정품 전용 풋프린트 & 티타늄 팩 추가",
                description = "데크 및 파쇄석 사이트 대비 보강",
                costAmount = 195_000L,
                placeOrPartner = "온라인 캠핑몰",
                createdAt = now - 350_000L,
            ),
            GearHistoryEvent(
                id = newId("evt"),
                gearId = g1.id,
                type = HistoryEventType.USAGE,
                date = "2026-10-24",
                title = "선자령 가을 백패킹 1박 2일 출격",
                description = "돌풍 12m/s 환경에서도 쾌적하게 숙면",
                placeOrPartner = "평창 선자령",
                createdAt = now - 20_000L,
            ),
            GearHistoryEvent(
                id = newId("evt"),
                gearId = g2.id,
                type = HistoryEventType.UPGRADE,
                date = "2026-03-12",
                title = "B+W 82mm Master UV 필터 장착",
                description = "대물렌즈 보호용 필터 결합",
                costAmount = 98_000L,
                placeOrPartner = "컨슈머 공식몰",
                createdAt = now - 280_000L,
            ),
            GearHistoryEvent(
                id = newId("evt"),
                gearId = g2.id,
                type = HistoryEventType.MAINTENANCE,
                date = "2026-11-10",
                title = "센서 및 렌즈 접점 클리닝 점검",
                description = "무상 클리닝 서비스 완료",
                costAmount = 0L,
                placeOrPartner = "소니 서비스센터 압구정",
                createdAt = now - 15_000L,
            ),
            GearHistoryEvent(
                id = newId("evt"),
                gearId = g3.id,
                type = HistoryEventType.SALE,
                date = "2026-08-05",
                title = "기변으로 인한 당근 직거래 방출",
                description = "박스 풀셋 보존 덕분에 감가 방어 성공!",
                costAmount = 730_000L,
                placeOrPartner = "당근마켓 직거래",
                createdAt = now - 5_000L,
            ),
        )

        updateAndPersist { cur ->
            cur.copy(
                gears = listOf(g1, g2, g3, g4) + cur.gears,
                events = sampleEvents + cur.events,
            )
        }
    }

    suspend fun clearAllData() {
        updateAndPersist { cur ->
            GearDatabaseSnapshot(
                categories = HobbyCategory.defaults(),
                gears = emptyList(),
                events = emptyList(),
                settings = cur.settings,
            )
        }
        withContext(Dispatchers.IO) {
            PhotoStorage.photoDir(appContext).listFiles()?.forEach { it.delete() }
            PhotoStorage.clearMemoryCache()
        }
    }

    private fun collectReferencedPhotos(
        gears: List<GearItem>,
        events: List<GearHistoryEvent>,
    ): Set<String> = buildSet {
        gears.forEach { addAll(it.photoPaths) }
        events.forEach { addAll(it.photoPaths) }
    }

    private fun newId(prefix: String): String {
        return "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(12)}"
    }

    companion object {
        /**
         * 장비 정보 수정 시 해당 장비의 영입·구매(PURCHASE) 및 방출(SALE) 이력을 자동 동기화한다.
         */
        fun syncEventsFromGearUpdate(
            oldGear: GearItem?,
            updatedGear: GearItem,
            events: List<GearHistoryEvent>,
            now: Long = System.currentTimeMillis(),
            idGenerator: () -> String = { "evt_${UUID.randomUUID().toString().replace("-", "").take(12)}" },
        ): List<GearHistoryEvent> {
            val nextEvents = events.toMutableList()

            // 1. 영입·구매(PURCHASE) 이력 동기화
            if (updatedGear.status != GearStatus.WISHLIST) {
                val normalizedPurchaseDate = DateMoneyUtils.normalizeStoredDate(updatedGear.purchaseDate)
                val purchaseIdx = nextEvents.indexOfFirst {
                    it.gearId == updatedGear.id && it.type == HistoryEventType.PURCHASE
                }
                if (purchaseIdx >= 0) {
                    val existing = nextEvents[purchaseIdx]
                    val nextTitle = if (shouldSyncAutoPurchaseTitle(existing.title, oldGear)) {
                        "${updatedGear.name} 영입 (${updatedGear.purchaseCondition.label})"
                    } else {
                        existing.title
                    }
                    val nextDescription = if (
                        oldGear != null &&
                        oldGear.purchaseStore.isNotBlank() &&
                        existing.description.trim() == "구매처: ${oldGear.purchaseStore}"
                    ) {
                        if (updatedGear.purchaseStore.isNotBlank()) "구매처: ${updatedGear.purchaseStore}" else ""
                    } else {
                        existing.description
                    }
                    nextEvents[purchaseIdx] = existing.copy(
                        date = normalizedPurchaseDate,
                        title = nextTitle,
                        description = nextDescription,
                        costAmount = updatedGear.purchasePrice,
                        placeOrPartner = updatedGear.purchaseStore,
                    )
                } else if (oldGear?.status == GearStatus.WISHLIST) {
                    // 위시리스트에서 보유 상태로 변경된 경우 영입 이력 자동 생성
                    nextEvents.add(
                        0,
                        GearHistoryEvent(
                            id = idGenerator(),
                            gearId = updatedGear.id,
                            type = HistoryEventType.PURCHASE,
                            date = normalizedPurchaseDate,
                            title = "${updatedGear.name} 영입 (${updatedGear.purchaseCondition.label})",
                            description = if (updatedGear.purchaseStore.isNotBlank()) "구매처: ${updatedGear.purchaseStore}" else "",
                            costAmount = updatedGear.purchasePrice,
                            placeOrPartner = updatedGear.purchaseStore,
                            createdAt = now,
                        ),
                    )
                }
            }

            // 2. 방출(SALE) 이력 동기화
            if (updatedGear.status == GearStatus.SOLD && updatedGear.soldDate.isNotBlank()) {
                val saleIdx = nextEvents.indexOfFirst {
                    it.gearId == updatedGear.id && it.type == HistoryEventType.SALE
                }
                if (saleIdx >= 0) {
                    val existing = nextEvents[saleIdx]
                    val nextTitle = if (shouldSyncAutoSaleTitle(existing.title, oldGear)) {
                        "${updatedGear.name} 방출 완료"
                    } else {
                        existing.title
                    }
                    val nextDescription = if (
                        oldGear != null &&
                        oldGear.soldStore.isNotBlank() &&
                        existing.description.trim() == "거래처: ${oldGear.soldStore}"
                    ) {
                        if (updatedGear.soldStore.isNotBlank()) "거래처: ${updatedGear.soldStore}" else ""
                    } else {
                        existing.description
                    }
                    nextEvents[saleIdx] = existing.copy(
                        date = updatedGear.soldDate,
                        title = nextTitle,
                        description = nextDescription,
                        costAmount = updatedGear.soldPrice,
                        placeOrPartner = updatedGear.soldStore,
                    )
                } else {
                    nextEvents.add(
                        0,
                        GearHistoryEvent(
                            id = idGenerator(),
                            gearId = updatedGear.id,
                            type = HistoryEventType.SALE,
                            date = updatedGear.soldDate,
                            title = "${updatedGear.name} 방출 완료",
                            description = if (updatedGear.soldStore.isNotBlank()) "거래처: ${updatedGear.soldStore}" else "",
                            costAmount = updatedGear.soldPrice,
                            placeOrPartner = updatedGear.soldStore,
                            createdAt = now + 1,
                        ),
                    )
                }
            }

            return nextEvents
        }

        /**
         * 타임라인 이력 추가/수정 시 장비 본체의 영입/방출/대여 정보를 자동 동기화한다.
         */
        fun syncGearsFromEventChange(
            event: GearHistoryEvent,
            gears: List<GearItem>,
            now: Long = System.currentTimeMillis(),
        ): List<GearItem> {
            return gears.map { gear ->
                if (gear.id != event.gearId) {
                    gear
                } else {
                    when (event.type) {
                        HistoryEventType.PURCHASE -> gear.copy(
                            status = if (gear.status == GearStatus.WISHLIST) GearStatus.ACTIVE else gear.status,
                            purchaseDate = DateMoneyUtils.normalizeStoredDate(event.date),
                            purchasePrice = event.costAmount,
                            purchaseStore = event.placeOrPartner,
                            updatedAt = now,
                        )
                        HistoryEventType.SALE -> gear.copy(
                            status = GearStatus.SOLD,
                            soldDate = event.date.ifBlank { gear.soldDate },
                            soldPrice = event.costAmount,
                            soldStore = event.placeOrPartner,
                            updatedAt = now,
                        )
                        HistoryEventType.LOAN -> gear.copy(
                            status = GearStatus.LOANED,
                            updatedAt = now,
                        )
                        HistoryEventType.RETURN -> gear.copy(
                            status = if (gear.status == GearStatus.LOANED) GearStatus.ACTIVE else gear.status,
                            updatedAt = now,
                        )
                        else -> gear.copy(updatedAt = now)
                    }
                }
            }
        }

        private fun shouldSyncAutoPurchaseTitle(existingTitle: String, oldGear: GearItem?): Boolean {
            val trimmed = existingTitle.trim()
            if (trimmed.isBlank()) return true
            if (oldGear == null) return false
            val oldAuto = "${oldGear.name} 영입 (${oldGear.purchaseCondition.label})"
            val oldWishlistAuto = "위시 달성! ${oldGear.name} 영입 (${oldGear.purchaseCondition.label})"
            return trimmed == oldAuto ||
                trimmed == oldWishlistAuto ||
                (trimmed.contains("영입 (") && trimmed.endsWith(")"))
        }

        private fun shouldSyncAutoSaleTitle(existingTitle: String, oldGear: GearItem?): Boolean {
            val trimmed = existingTitle.trim()
            if (trimmed.isBlank()) return true
            if (oldGear == null) return false
            return trimmed == "${oldGear.name} 방출 완료" || trimmed.endsWith("방출 완료")
        }
    }
}
