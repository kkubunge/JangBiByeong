package com.kkubunge.jangbibyeong.domain

import com.kkubunge.jangbibyeong.model.GearHistoryEvent
import com.kkubunge.jangbibyeong.model.GearItem
import com.kkubunge.jangbibyeong.model.GearStatus
import com.kkubunge.jangbibyeong.model.HistoryEventType
import com.kkubunge.jangbibyeong.model.HobbyCategory
import com.kkubunge.jangbibyeong.util.DateMoneyUtils

data class GearMetrics(
    val extraExpense: Long,
    val totalInvested: Long,
    val netCost: Long,
    val saleProfitOrLoss: Long?,
    val usageCount: Int,
    val costPerUse: Long?,
    val holdingDays: Int?,
    val costPerDay: Long?,
    val lastUsedDate: String?,
    val daysSinceLastUse: Int?,
    val warrantyRemainingDays: Int?,
)

data class CategorySpendStat(
    val category: HobbyCategory,
    val ownedCount: Int,
    val totalCount: Int,
    val currentInvested: Long,
    val cumulativeSpent: Long,
    val shareRatio: Float,
)

data class GearInsightItem(
    val gear: GearItem,
    val metrics: GearMetrics,
)

data class PortfolioSummary(
    val ownedCount: Int,
    val activeCount: Int,
    val soldCount: Int,
    val wishlistCount: Int,
    val currentOwnedInvested: Long,
    val soldInvestedTotal: Long,
    val soldRecoveredTotal: Long,
    val recoveryRatePercent: Int,
    val lifetimeNetSpent: Long,
    val wishlistBudgetTotal: Long,
    val totalUsageCount: Int,
    val categoryStats: List<CategorySpendStat>,
    val bestValueGears: List<GearInsightItem>,
    val dustyGears: List<GearInsightItem>,
    val expiringWarrantyGears: List<GearInsightItem>,
)

object GearAnalytics {

    fun computeGearMetrics(
        gear: GearItem,
        events: List<GearHistoryEvent>,
        today: String = DateMoneyUtils.todayString(),
    ): GearMetrics {
        val gearEvents = events.filter { it.gearId == gear.id }
        val extraExpense = gearEvents
            .filter { it.type.isAdditionalExpense && it.costAmount > 0L }
            .sumOf { it.costAmount }

        val totalInvested = gear.purchasePrice + extraExpense
        val isSold = gear.status == GearStatus.SOLD
        val netCost = if (isSold) {
            totalInvested - gear.soldPrice
        } else {
            totalInvested
        }
        val saleProfitOrLoss = if (isSold) {
            gear.soldPrice - totalInvested
        } else {
            null
        }

        val loggedUsages = gearEvents.filter { it.type == HistoryEventType.USAGE }
        val usageCount = (gear.manualUsageOffset + loggedUsages.size).coerceAtLeast(0)
        val costPerUse = if (usageCount > 0 && gear.status != GearStatus.WISHLIST) {
            (netCost.coerceAtLeast(0L)) / usageCount
        } else {
            null
        }

        val endDate = if (isSold && gear.soldDate.isNotBlank()) gear.soldDate else today
        val holdingDays = if (gear.status != GearStatus.WISHLIST && gear.purchaseDate.isNotBlank()) {
            DateMoneyUtils.daysBetweenInclusive(gear.purchaseDate, endDate)
        } else {
            null
        }
        val costPerDay = if (holdingDays != null && holdingDays > 0) {
            (netCost.coerceAtLeast(0L)) / holdingDays
        } else {
            null
        }

        val lastUsedDate = loggedUsages
            .map { it.date }
            .filter { DateMoneyUtils.parseEpochDay(it) != null }
            .maxOrNull()

        val referenceIdleDate = lastUsedDate ?: gear.purchaseDate.takeIf { it.isNotBlank() }
        val daysSinceLastUse = if (gear.status.isOwnedNow && referenceIdleDate != null) {
            DateMoneyUtils.daysUntil(referenceIdleDate, today)?.coerceAtLeast(0)
        } else {
            null
        }

        val warrantyRemainingDays = if (gear.status.isOwnedNow && gear.warrantyEndDate.isNotBlank()) {
            DateMoneyUtils.daysUntil(today, gear.warrantyEndDate)
        } else {
            null
        }

        return GearMetrics(
            extraExpense = extraExpense,
            totalInvested = totalInvested,
            netCost = netCost,
            saleProfitOrLoss = saleProfitOrLoss,
            usageCount = usageCount,
            costPerUse = costPerUse,
            holdingDays = holdingDays,
            costPerDay = costPerDay,
            lastUsedDate = lastUsedDate,
            daysSinceLastUse = daysSinceLastUse,
            warrantyRemainingDays = warrantyRemainingDays,
        )
    }

    fun buildPortfolioSummary(
        categories: List<HobbyCategory>,
        gears: List<GearItem>,
        events: List<GearHistoryEvent>,
        today: String = DateMoneyUtils.todayString(),
    ): PortfolioSummary {
        val eventsByGear = events.groupBy { it.gearId }
        val insights = gears.map { gear ->
            GearInsightItem(
                gear = gear,
                metrics = computeGearMetrics(gear, eventsByGear[gear.id].orEmpty(), today),
            )
        }

        val owned = insights.filter { it.gear.status.isOwnedNow }
        val sold = insights.filter { it.gear.status == GearStatus.SOLD }
        val wishlist = insights.filter { it.gear.status == GearStatus.WISHLIST }

        val currentOwnedInvested = owned.sumOf { it.metrics.totalInvested }
        val soldInvestedTotal = sold.sumOf { it.metrics.totalInvested }
        val soldRecoveredTotal = sold.sumOf { it.gear.soldPrice }
        val recoveryRatePercent = if (soldInvestedTotal > 0L) {
            ((soldRecoveredTotal * 100L) / soldInvestedTotal).toInt()
        } else {
            0
        }

        val lifetimeNetSpent = currentOwnedInvested + soldInvestedTotal - soldRecoveredTotal
        val wishlistBudgetTotal = wishlist.sumOf {
            if (it.gear.targetPrice > 0L) it.gear.targetPrice else it.gear.purchasePrice
        }
        val totalUsageCount = (owned + sold).sumOf { it.metrics.usageCount }

        val categoryMap = categories.associateBy { it.id }
        val fallbackCategory = HobbyCategory(id = "etc", name = "기타 취미", emoji = "🧰", sortOrder = 999)

        val nonWishlist = owned + sold
        val totalCategoryDenominator = nonWishlist.sumOf { it.metrics.totalInvested }.coerceAtLeast(1L)

        val categoryStats = nonWishlist
            .groupBy { categoryMap[it.gear.categoryId] ?: fallbackCategory }
            .map { (cat, items) ->
                val curInv = items.filter { it.gear.status.isOwnedNow }.sumOf { it.metrics.totalInvested }
                val cumSpent = items.sumOf { it.metrics.totalInvested }
                CategorySpendStat(
                    category = cat,
                    ownedCount = items.count { it.gear.status.isOwnedNow },
                    totalCount = items.size,
                    currentInvested = curInv,
                    cumulativeSpent = cumSpent,
                    shareRatio = (cumSpent.toFloat() / totalCategoryDenominator.toFloat()).coerceIn(0f, 1f),
                )
            }
            .sortedByDescending { it.cumulativeSpent }

        val bestValueGears = (owned + sold)
            .filter { it.metrics.usageCount >= 1 && it.metrics.costPerUse != null }
            .sortedWith(
                compareByDescending<GearInsightItem> { it.metrics.usageCount }
                    .thenBy { it.metrics.costPerUse ?: Long.MAX_VALUE },
            )
            .take(5)

        val dustyGears = owned
            .filter { (it.metrics.daysSinceLastUse ?: 0) >= 45 }
            .sortedByDescending { it.metrics.daysSinceLastUse ?: 0 }
            .take(5)

        val expiringWarrantyGears = owned
            .filter {
                val rem = it.metrics.warrantyRemainingDays
                rem != null && rem in 0..90
            }
            .sortedBy { it.metrics.warrantyRemainingDays ?: Int.MAX_VALUE }
            .take(5)

        return PortfolioSummary(
            ownedCount = owned.size,
            activeCount = owned.count { it.gear.status == GearStatus.ACTIVE },
            soldCount = sold.size,
            wishlistCount = wishlist.size,
            currentOwnedInvested = currentOwnedInvested,
            soldInvestedTotal = soldInvestedTotal,
            soldRecoveredTotal = soldRecoveredTotal,
            recoveryRatePercent = recoveryRatePercent,
            lifetimeNetSpent = lifetimeNetSpent,
            wishlistBudgetTotal = wishlistBudgetTotal,
            totalUsageCount = totalUsageCount,
            categoryStats = categoryStats,
            bestValueGears = bestValueGears,
            dustyGears = dustyGears,
            expiringWarrantyGears = expiringWarrantyGears,
        )
    }
}
