package com.kkubunge.jangbibyeong.model

import kotlinx.serialization.Serializable

@Serializable
data class HobbyCategory(
    val id: String,
    val name: String,
    val emoji: String,
    val sortOrder: Int = 0,
) {
    companion object {
        fun defaults(): List<HobbyCategory> = listOf(
            HobbyCategory(id = "camping", name = "캠핑·백패킹", emoji = "⛺", sortOrder = 0),
            HobbyCategory(id = "camera", name = "카메라·사진", emoji = "📷", sortOrder = 1),
            HobbyCategory(id = "cycling", name = "자전거·라이딩", emoji = "🚴", sortOrder = 2),
            HobbyCategory(id = "audio", name = "오디오·음향", emoji = "🎧", sortOrder = 3),
            HobbyCategory(id = "coffee", name = "커피·홈카페", emoji = "☕", sortOrder = 4),
            HobbyCategory(id = "desk", name = "키보드·데스크", emoji = "⌨️", sortOrder = 5),
            HobbyCategory(id = "fishing", name = "낚시", emoji = "🎣", sortOrder = 6),
            HobbyCategory(id = "hiking", name = "등산·트레킹", emoji = "🥾", sortOrder = 7),
            HobbyCategory(id = "sports", name = "골프·스포츠", emoji = "⛳", sortOrder = 8),
            HobbyCategory(id = "music", name = "악기·음악", emoji = "🎸", sortOrder = 9),
            HobbyCategory(id = "etc", name = "기타 취미", emoji = "🧰", sortOrder = 10),
        )
    }
}

@Serializable
enum class GearStatus(
    val label: String,
    val shortLabel: String,
    val isOwnedNow: Boolean,
) {
    ACTIVE(label = "주력 사용 중", shortLabel = "사용 중", isOwnedNow = true),
    STORED(label = "보관·서브", shortLabel = "보관 중", isOwnedNow = true),
    MAINTENANCE(label = "정비·수리 중", shortLabel = "수리 중", isOwnedNow = true),
    LOANED(label = "지인 대여 중", shortLabel = "대여 중", isOwnedNow = true),
    SOLD(label = "방출·매각 완료", shortLabel = "방출됨", isOwnedNow = false),
    WISHLIST(label = "영입 위시리스트", shortLabel = "위시", isOwnedNow = false),
}

@Serializable
enum class PurchaseCondition(val label: String) {
    NEW("신품 구매"),
    LIKE_NEW("민트급 중고"),
    USED("중고 영입"),
    GIFT("선물·협찬"),
    CUSTOM("자작·드래곤볼"),
}

@Serializable
enum class HistoryEventType(
    val label: String,
    val emoji: String,
    val isAdditionalExpense: Boolean = false,
) {
    PURCHASE(label = "영입·구매", emoji = "🛒", isAdditionalExpense = false),
    USAGE(label = "실사용·출격", emoji = "🏕️", isAdditionalExpense = false),
    MAINTENANCE(label = "정비·세척·관리", emoji = "🧰", isAdditionalExpense = true),
    REPAIR(label = "수리·A/S", emoji = "🔧", isAdditionalExpense = true),
    UPGRADE(label = "튜닝·파츠 추가", emoji = "⚡", isAdditionalExpense = true),
    LOAN(label = "대여해 줌", emoji = "🤝", isAdditionalExpense = false),
    RETURN(label = "반납받음", emoji = "📥", isAdditionalExpense = false),
    NOTE(label = "상태·시세 메모", emoji = "📝", isAdditionalExpense = false),
    SALE(label = "방출·매각", emoji = "💸", isAdditionalExpense = false),
}

@Serializable
data class SpecEntry(
    val key: String,
    val value: String,
)

@Serializable
data class GearItem(
    val id: String,
    val categoryId: String,
    val subCategory: String = "",
    val name: String,
    val brand: String = "",
    val nickname: String = "",
    val status: GearStatus = GearStatus.ACTIVE,
    val purchaseCondition: PurchaseCondition = PurchaseCondition.NEW,
    val purchaseDate: String = "",
    val purchasePrice: Long = 0L,
    val purchaseStore: String = "",
    val warrantyEndDate: String = "",
    val serialNumber: String = "",
    val soldDate: String = "",
    val soldPrice: Long = 0L,
    val soldStore: String = "",
    val targetPrice: Long = 0L,
    val purchaseLink: String = "",
    val rating: Int = 0,
    val specs: List<SpecEntry> = emptyList(),
    val memo: String = "",
    val photoPaths: List<String> = emptyList(),
    val manualUsageOffset: Int = 0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

@Serializable
data class GearHistoryEvent(
    val id: String,
    val gearId: String,
    val type: HistoryEventType,
    val date: String,
    val title: String,
    val description: String = "",
    val costAmount: Long = 0L,
    val placeOrPartner: String = "",
    val photoPaths: List<String> = emptyList(),
    val createdAt: Long = 0L,
)

@Serializable
enum class ThemeMode(val label: String) {
    SYSTEM("시스템 설정 따름"),
    LIGHT("라이트 모드"),
    DARK("다크 모드"),
}

@Serializable
data class AppSettings(
    val autoCheckUpdateOnLaunch: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val skippedUpdateVersionCode: Int = 0,
    val geminiApiKey: String = "",
    val preferKoreanGearNames: Boolean = true,
)

@Serializable
data class GearDatabaseSnapshot(
    val schemaVersion: Int = 1,
    val categories: List<HobbyCategory> = HobbyCategory.defaults(),
    val gears: List<GearItem> = emptyList(),
    val events: List<GearHistoryEvent> = emptyList(),
    val settings: AppSettings = AppSettings(),
)
