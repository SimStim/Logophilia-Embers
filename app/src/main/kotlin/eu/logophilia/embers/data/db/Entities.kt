package eu.logophilia.embers.data.db

import androidx.room.Entity
import androidx.room.Index

/**
 * Daily grain. One row per title, marketplace and day. Orders and KENP are
 * merged into the same row because they share the same key.
 */
@Entity(
    tableName = "activity_day",
    primaryKeys = ["date", "asin", "marketplace"],
    indices = [Index("date"), Index("asin")],
)
data class ActivityDayEntity(
    val date: String,
    val asin: String,
    val title: String,
    val marketplace: String,
    val paidUnits: Double = 0.0,
    val freeUnits: Double = 0.0,
    val pagesRead: Double = 0.0,
    val pagesListened: Double = 0.0,
    val updatedAt: Long = 0L,
)

/**
 * Monthly grain. Kept separate from [ActivityDayEntity] so the monthly KENP
 * rows (printed as the first of the month by KDP) can never overwrite a real
 * day-1 value.
 */
@Entity(
    tableName = "activity_month",
    primaryKeys = ["month", "asin", "marketplace"],
    indices = [Index("month"), Index("asin")],
)
data class ActivityMonthEntity(
    val month: String,
    val asin: String,
    val title: String,
    val marketplace: String,
    val paidUnits: Double = 0.0,
    val freeUnits: Double = 0.0,
    val pagesRead: Double = 0.0,
    val pagesListened: Double = 0.0,
    val updatedAt: Long = 0L,
)

@Entity(
    tableName = "royalty_day",
    primaryKeys = [
        "date", "asin", "marketplace", "format",
        "royaltyType", "transactionType", "currency",
    ],
    indices = [Index("date"), Index("asin")],
)
data class RoyaltyDayEntity(
    val date: String,
    val asin: String,
    val title: String,
    val marketplace: String,
    val format: String,
    val royaltyType: String,
    val transactionType: String,
    val currency: String,
    val unitsSold: Double = 0.0,
    val unitsRefunded: Double = 0.0,
    val netUnits: Double = 0.0,
    val royalty: Double = 0.0,
    val updatedAt: Long = 0L,
)

@Entity(
    tableName = "royalty_month",
    primaryKeys = [
        "month", "asin", "marketplace", "format",
        "royaltyType", "transactionType", "currency",
    ],
    indices = [Index("month"), Index("asin")],
)
data class RoyaltyMonthEntity(
    val month: String,
    val asin: String,
    val title: String,
    val marketplace: String,
    val format: String,
    val royaltyType: String,
    val transactionType: String,
    val currency: String,
    val unitsSold: Double = 0.0,
    val unitsRefunded: Double = 0.0,
    val netUnits: Double = 0.0,
    val royalty: Double = 0.0,
    val updatedAt: Long = 0L,
)

@Entity(tableName = "summary_month")
data class SummaryMonthEntity(
    @androidx.room.PrimaryKey val month: String,
    val paidUnitsEbook: Double = 0.0,
    val freeUnitsEbook: Double = 0.0,
    val netUnitsPaperback: Double = 0.0,
    val netUnitsHardcover: Double = 0.0,
    val netUnitsAudiobook: Double = 0.0,
    val kollBorrows: Double? = null,
    val kenp: Double = 0.0,
    val updatedAt: Long = 0L,
)

@Entity(
    tableName = "summary_currency",
    primaryKeys = ["month", "currency"],
)
data class SummaryCurrencyEntity(
    val month: String,
    val currency: String,
    val royalty: Double,
)

@Entity(tableName = "title")
data class TitleEntity(
    @androidx.room.PrimaryKey val asin: String,
    val title: String,
    val author: String,
    val updatedAt: Long = 0L,
)

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @androidx.room.PrimaryKey val id: Int = 1,
    val lastSyncAt: Long? = null,
    val oldestDayFetched: String? = null,
    val newestDayFetched: String? = null,
    val backfillComplete: Boolean = false,
    val backfillNext: String? = null,
    val monthlySeedDone: Boolean = false,
    val lastMonthlySyncAt: Long? = null,
    val schemaVersion: Int = 1,
)
