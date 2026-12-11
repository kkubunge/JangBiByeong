package com.kkubunge.jangbibyeong

import com.kkubunge.jangbibyeong.ai.AiDebugLogger
import com.kkubunge.jangbibyeong.ai.GearSpecSearchService
import com.kkubunge.jangbibyeong.data.GearRepository
import com.kkubunge.jangbibyeong.domain.GearAnalytics
import com.kkubunge.jangbibyeong.model.GearHistoryEvent
import com.kkubunge.jangbibyeong.model.GearItem
import com.kkubunge.jangbibyeong.model.GearStatus
import com.kkubunge.jangbibyeong.model.HistoryEventType
import com.kkubunge.jangbibyeong.model.HobbyCategory
import com.kkubunge.jangbibyeong.model.PurchaseCondition
import com.kkubunge.jangbibyeong.update.AppUpdater
import com.kkubunge.jangbibyeong.update.RemoteVersionInfo
import com.kkubunge.jangbibyeong.util.DateMoneyUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GearAnalyticsTest {

    @Test
    fun computeGearMetrics_calculatesTotalInvestedAndCostPerUse() {
        val gear = GearItem(
            id = "g1",
            categoryId = "camping",
            name = "알락 2",
            status = GearStatus.ACTIVE,
            purchaseDate = "2026-01-01",
            purchasePrice = 1_000_000L,
            warrantyEndDate = "2026-12-31",
            manualUsageOffset = 3,
        )
        val events = listOf(
            GearHistoryEvent(
                id = "e1",
                gearId = "g1",
                type = HistoryEventType.UPGRADE,
                date = "2026-01-05",
                title = "풋프린트 추가",
                costAmount = 200_000L,
            ),
            GearHistoryEvent(
                id = "e2",
                gearId = "g1",
                type = HistoryEventType.USAGE,
                date = "2026-02-10",
                title = "동계 캠핑",
            ),
        )

        val metrics = GearAnalytics.computeGearMetrics(
            gear = gear,
            events = events,
            today = "2026-11-30",
        )

        assertEquals(200_000L, metrics.extraExpense)
        assertEquals(1_200_000L, metrics.totalInvested)
        assertEquals(4, metrics.usageCount)
        assertEquals(300_000L, metrics.costPerUse)
        assertNotNull(metrics.holdingDays)
        assertEquals(31, metrics.warrantyRemainingDays)
    }

    @Test
    fun buildPortfolioSummary_aggregatesOwnedAndSoldCorrectly() {
        val categories = HobbyCategory.defaults()
        val gears = listOf(
            GearItem(
                id = "g1",
                categoryId = "camera",
                name = "FE 24-70 GM II",
                status = GearStatus.ACTIVE,
                purchaseDate = "2026-03-01",
                purchasePrice = 2_000_000L,
                manualUsageOffset = 10,
            ),
            GearItem(
                id = "g2",
                categoryId = "coffee",
                name = "Niche Zero",
                status = GearStatus.SOLD,
                purchaseDate = "2025-01-01",
                purchasePrice = 1_000_000L,
                soldDate = "2026-06-01",
                soldPrice = 750_000L,
                manualUsageOffset = 100,
            ),
            GearItem(
                id = "g3",
                categoryId = "desk",
                name = "커스텀 키보드",
                status = GearStatus.WISHLIST,
                targetPrice = 400_000L,
            ),
        )

        val summary = GearAnalytics.buildPortfolioSummary(
            categories = categories,
            gears = gears,
            events = emptyList(),
            today = "2026-11-30",
        )

        assertEquals(1, summary.ownedCount)
        assertEquals(1, summary.soldCount)
        assertEquals(1, summary.wishlistCount)
        assertEquals(2_000_000L, summary.currentOwnedInvested)
        assertEquals(1_000_000L, summary.soldInvestedTotal)
        assertEquals(750_000L, summary.soldRecoveredTotal)
        assertEquals(75, summary.recoveryRatePercent)
        assertEquals(2_250_000L, summary.lifetimeNetSpent)
        assertEquals(400_000L, summary.wishlistBudgetTotal)
    }

    @Test
    fun appUpdater_detectsNewerVersionCodeOrBuildId() {
        val remoteNewerCode = RemoteVersionInfo(
            versionCode = 105,
            versionName = "1.0.5",
            buildId = "abc1234",
            apkUrl = "https://example.com/app.apk",
        )
        assertTrue(
            AppUpdater.isNewerVersion(
                installedVersionCode = 104,
                installedBuildId = "9999999",
                remote = remoteNewerCode,
            ),
        )
        assertFalse(
            AppUpdater.isNewerVersion(
                installedVersionCode = 105,
                installedBuildId = "abc1234",
                remote = remoteNewerCode,
            ),
        )
        assertTrue(
            AppUpdater.isNewerVersion(
                installedVersionCode = 105,
                installedBuildId = "old0000",
                remote = remoteNewerCode,
            ),
        )
    }

    @Test
    fun gearSpecSearchService_parsesJsonWithMarkdownWrapper() {
        val raw = """
            ```json
            {
              "officialName": "체어제로 (Chair Zero)",
              "brand": "헬리녹스 (Helinox)",
              "brandCountry": "🇰🇷 대한민국",
              "categoryId": "camping",
              "subCategory": "초경량 백패킹 체어",
              "estimatedPriceWon": 159000,
              "specs": [
                {"key": "무게", "value": "490g (케이스 포함 510g)"},
                {"key": "내하중", "value": "120kg"},
                {"key": "프레임", "value": "DAC 알루미늄 합금"}
              ],
              "summary": "500ml 생수병보다 가벼운 초경량 백패킹 의자."
            }
            ```
        """.trimIndent()

        val parsed = GearSpecSearchService.parseGearSpecJson(
            rawText = raw,
            fallbackName = "체어제로",
        )

        assertNotNull(parsed)
        assertEquals("체어제로 (Chair Zero)", parsed!!.officialName)
        assertEquals("헬리녹스 (Helinox)", parsed.brand)
        assertEquals("🇰🇷 대한민국", parsed.brandCountry)
        assertEquals("camping", parsed.categoryId)
        assertEquals(159_000L, parsed.estimatedPriceWon)
        assertEquals(4, parsed.specs.size)
        assertEquals("브랜드 국가", parsed.specs[0].key)
        assertEquals("🇰🇷 대한민국", parsed.specs[0].value)
        assertEquals("무게", parsed.specs[1].key)
    }

    @Test
    fun gearSpecSearchService_buildsMultimodalRequestBodyWithInlineImage() {
        val service = GearSpecSearchService()
        val body = service.buildRequestBody(
            prompt = "사진 속 장비를 분석해줘",
            base64Jpeg = "DUMMY_BASE64_IMAGE_DATA",
            useGoogleSearch = true,
        )

        assertTrue(body.contains("\"inlineData\""))
        assertTrue(body.contains("\"mimeType\":\"image/jpeg\""))
        assertTrue(body.contains("DUMMY_BASE64_IMAGE_DATA"))
        assertTrue(body.contains("\"google_search\""))
    }

    @Test
    fun aiDebugLogger_sanitizesAndMasksApiKeyProperly() {
        val dirtyKey = "  GEMINI_API_KEY=\"AIzaSyDummyKey1234567890\" \n "
        val clean = AiDebugLogger.sanitizeApiKey(dirtyKey)
        assertEquals("AIzaSyDummyKey1234567890", clean)

        val masked = AiDebugLogger.maskApiKey(dirtyKey)
        assertTrue(masked.startsWith("AIzaSy...7890"))
    }

    @Test
    fun gearSpecSearchService_localizesEnglishBrandAndParsesKoreanNameJson() {
        assertEquals("스노우피크(Snow Peak)", GearSpecSearchService.localizeBrandFallback("Snow Peak"))
        assertEquals("소니(Sony)", GearSpecSearchService.localizeBrandFallback("Sony"))
        assertEquals("힐레베르그(Hilleberg)", GearSpecSearchService.localizeBrandFallback("Hilleberg"))

        val parsed = GearSpecSearchService.parseKoreanNameJson(
            rawText = """{"brand":"스노우피크(Snow Peak)","name":"랜드브리즈 프로 에어(Land Breeze Pro.air)"}""",
            fallbackName = "Land Breeze Pro.air",
            fallbackBrand = "Snow Peak",
        )
        assertNotNull(parsed)
        assertEquals("랜드브리즈 프로 에어(Land Breeze Pro.air)", parsed!!.first)
        assertEquals("스노우피크(Snow Peak)", parsed.second)

        assertEquals("🇯🇵", GearSpecSearchService.extractCountryFlagEmoji("🇯🇵 일본"))
        assertEquals("🇸🇪", GearSpecSearchService.extractCountryFlagEmoji("🇸🇪 스웨덴"))
        assertEquals("🇰🇷", GearSpecSearchService.extractCountryFlagEmoji("대한민국"))
    }

    @Test
    fun syncEventsFromGearUpdate_updatesPurchaseEventAndPreservesCustomMemo() {
        val oldGear = GearItem(
            id = "g1",
            categoryId = "camping",
            name = "알피니스트2 울트라",
            status = GearStatus.ACTIVE,
            purchaseCondition = PurchaseCondition.NEW,
            purchaseDate = "2026-05-31",
            purchasePrice = 1_104_000L,
            purchaseStore = "조이웍스",
        )
        val updatedGear = oldGear.copy(
            name = "알피니스트 2 울트라 (Alpinist 2 Ultra)",
            purchaseDate = "2026-06-01",
            purchasePrice = 1_150_000L,
            purchaseStore = "조이웍스 공식몰",
            purchaseCondition = PurchaseCondition.LIKE_NEW,
        )
        val purchaseEvent = GearHistoryEvent(
            id = "e1",
            gearId = "g1",
            type = HistoryEventType.PURCHASE,
            date = "2026-05-31",
            title = "알피니스트2 울트라 영입 (신품 구매)",
            description = "풋프린트 포함",
            costAmount = 1_104_000L,
            placeOrPartner = "조이웍스",
        )

        val synced = GearRepository.syncEventsFromGearUpdate(
            oldGear = oldGear,
            updatedGear = updatedGear,
            events = listOf(purchaseEvent),
        )

        assertEquals(1, synced.size)
        val evt = synced.first()
        assertEquals("2026-06-01", evt.date)
        assertEquals(1_150_000L, evt.costAmount)
        assertEquals("조이웍스 공식몰", evt.placeOrPartner)
        assertEquals("알피니스트 2 울트라 (Alpinist 2 Ultra) 영입 (민트급 중고)", evt.title)
        assertEquals("풋프린트 포함", evt.description)
    }

    @Test
    fun syncGearsFromEventChange_updatesGearPurchaseAndSaleFields() {
        val gear = GearItem(
            id = "g1",
            categoryId = "camping",
            name = "알피니스트 2 울트라",
            status = GearStatus.ACTIVE,
            purchaseDate = "2026-05-31",
            purchasePrice = 1_150_000L,
            purchaseStore = "조이웍스",
        )
        val editedPurchaseEvent = GearHistoryEvent(
            id = "e1",
            gearId = "g1",
            type = HistoryEventType.PURCHASE,
            date = "2026-05-20",
            title = "알피니스트 2 울트라 영입",
            costAmount = 1_104_000L,
            placeOrPartner = "조이웍스 세일",
        )

        val afterPurchaseEdit = GearRepository.syncGearsFromEventChange(
            event = editedPurchaseEvent,
            gears = listOf(gear),
        ).first()

        assertEquals("2026-05-20", afterPurchaseEdit.purchaseDate)
        assertEquals(1_104_000L, afterPurchaseEdit.purchasePrice)
        assertEquals("조이웍스 세일", afterPurchaseEdit.purchaseStore)

        val saleEvent = GearHistoryEvent(
            id = "e2",
            gearId = "g1",
            type = HistoryEventType.SALE,
            date = "2026-12-09",
            title = "방출 완료",
            costAmount = 950_000L,
            placeOrPartner = "당근마켓",
        )
        val afterSale = GearRepository.syncGearsFromEventChange(
            event = saleEvent,
            gears = listOf(afterPurchaseEdit),
        ).first()

        assertEquals(GearStatus.SOLD, afterSale.status)
        assertEquals("2026-12-09", afterSale.soldDate)
        assertEquals(950_000L, afterSale.soldPrice)
        assertEquals("당근마켓", afterSale.soldStore)
    }

    @Test
    fun dateMoneyUtils_supportsFullYearMonthAndUnknownPurchaseDates() {
        // 년·월·일
        assertNotNull(DateMoneyUtils.parseEpochDay("2026-05-31"))
        assertFalse(DateMoneyUtils.isYearMonthFormat("2026-05-31"))
        assertEquals("2026-05-31", DateMoneyUtils.formatDisplayDate("2026-05-31"))

        // 년·월만 (해당 월 1일 기준으로 보유 기간 계산 가능)
        assertTrue(DateMoneyUtils.isYearMonthFormat("2026-05"))
        assertEquals(2026 to 5, DateMoneyUtils.parseYearMonth("2026-05"))
        assertEquals("2026-05", DateMoneyUtils.formatYearMonth(2026, 5))
        assertEquals(
            DateMoneyUtils.parseEpochDay("2026-05-01"),
            DateMoneyUtils.parseEpochDay("2026-05"),
        )
        assertEquals(31, DateMoneyUtils.daysBetweenInclusive("2026-05", "2026-05-31"))

        // 모름
        assertTrue(DateMoneyUtils.isUnknownDate(""))
        assertTrue(DateMoneyUtils.isUnknownDate("모름"))
        assertEquals("", DateMoneyUtils.normalizeStoredDate("모름"))
        assertNull(DateMoneyUtils.parseEpochDay(""))
        assertNull(DateMoneyUtils.parseEpochDay("모름"))
        assertEquals("모름", DateMoneyUtils.formatDisplayDate(""))
        assertEquals("날짜 모름", DateMoneyUtils.formatDisplayDate("", "날짜 모름"))
    }
}
