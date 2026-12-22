package eu.logophilia.embers.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ActivityDayEntity::class,
        ActivityMonthEntity::class,
        RoyaltyDayEntity::class,
        RoyaltyMonthEntity::class,
        RoyaltyEstimateMonthEntity::class,
        MarketplaceEstimateMonthEntity::class,
        MarketplaceEstimateDayEntity::class,
        TitleEstimateDayEntity::class,
        TitleMarketplaceEstimateMonthEntity::class,
        SummaryMonthEntity::class,
        SummaryCurrencyEntity::class,
        TitleEntity::class,
        TitleBsrEntity::class,
        SyncStateEntity::class,
        EstimateMonthStateEntity::class,
        TitleEstimateSyncStateEntity::class,
        RoyaltyDayStateEntity::class,
        LogDayStateEntity::class,
        SummarySnapshotEntity::class,
    ],
    version = 19,
    exportSchema = true,
)
abstract class EmbersDatabase : RoomDatabase() {
    abstract fun activityDao(): ActivityDao
    abstract fun royaltyDao(): RoyaltyDao
    abstract fun royaltyEstimateDao(): RoyaltyEstimateDao
    abstract fun marketplaceEstimateDao(): MarketplaceEstimateDao
    abstract fun marketplaceEstimateDayDao(): MarketplaceEstimateDayDao
    abstract fun titleEstimateDayDao(): TitleEstimateDayDao
    abstract fun titleMarketplaceEstimateDao(): TitleMarketplaceEstimateDao
    abstract fun summaryDao(): SummaryDao
    abstract fun titleDao(): TitleDao
    abstract fun titleBsrDao(): TitleBsrDao
    abstract fun syncStateDao(): SyncStateDao
    abstract fun estimateMonthStateDao(): EstimateMonthStateDao
    abstract fun titleEstimateSyncStateDao(): TitleEstimateSyncStateDao
    abstract fun royaltyDayStateDao(): RoyaltyDayStateDao
    abstract fun logDayStateDao(): LogDayStateDao
    abstract fun summarySnapshotDao(): SummarySnapshotDao

    companion object {
        private const val NAME = "embers.db"

        /**
         * Version 2 adds [RoyaltyEstimateMonthEntity]. The existing order and
         * activity tables are untouched, so a device update keeps its history.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `royalty_estimate_month` (
                        `month` TEXT NOT NULL,
                        `asin` TEXT NOT NULL,
                        `format` TEXT NOT NULL,
                        `currency` TEXT NOT NULL,
                        `orderRoyalty` REAL NOT NULL,
                        `pagesReadRoyalty` REAL NOT NULL,
                        `totalRoyalty` REAL NOT NULL,
                        `kenpRate` REAL NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`month`, `asin`, `format`, `currency`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_royalty_estimate_month_month` " +
                        "ON `royalty_estimate_month` (`month`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_royalty_estimate_month_asin` " +
                        "ON `royalty_estimate_month` (`asin`)",
                )
            }
        }

        /**
         * Version 3 adds [TitleBsrEntity]. Sales-rank history is auxiliary, so
         * the table starts empty and the next sync fills it.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `title_bsr` (
                        `asin` TEXT NOT NULL,
                        `bestPaidRank` INTEGER,
                        `bestPaidDate` TEXT,
                        `fetchedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`asin`)
                    )
                    """.trimIndent(),
                )
            }
        }

        /**
         * Version 4 adds [MarketplaceEstimateMonthEntity]. It is a new table,
         * so the existing native order and converted title estimates survive
         * the update and the next sync fills the marketplace breakdown.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `marketplace_estimate_month` (
                        `month` TEXT NOT NULL,
                        `marketplace` TEXT NOT NULL,
                        `currency` TEXT NOT NULL,
                        `amount` REAL NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`month`, `marketplace`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_marketplace_estimate_month_month` " +
                        "ON `marketplace_estimate_month` (`month`)",
                )
            }
        }

        /**
         * Version 5 splits each marketplace estimate into its order and
         * pages-read shares so a second pie can show the two sources. Existing
         * rows keep their total and start with zero shares; the archive replay
         * backfills them from the stored JSON, and the next sync refreshes the
         * current and previous months.
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `marketplace_estimate_month` " +
                        "ADD COLUMN `orderAmount` REAL NOT NULL DEFAULT 0",
                )
                db.execSQL(
                    "ALTER TABLE `marketplace_estimate_month` " +
                        "ADD COLUMN `pagesReadAmount` REAL NOT NULL DEFAULT 0",
                )
            }
        }

        /**
         * Version 6 adds the native-currency per-title marketplace estimates.
         * The table starts empty; the next sync fills the current and previous
         * months, and the archive replay backfills older captured months.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `title_marketplace_estimate_month` (
                        `month` TEXT NOT NULL,
                        `asin` TEXT NOT NULL,
                        `marketplace` TEXT NOT NULL,
                        `currency` TEXT NOT NULL,
                        `amount` REAL NOT NULL,
                        `orderAmount` REAL NOT NULL,
                        `pagesReadAmount` REAL NOT NULL,
                        `convertedAmount` REAL NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`month`, `asin`, `marketplace`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_title_marketplace_estimate_month_month` " +
                        "ON `title_marketplace_estimate_month` (`month`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_title_marketplace_estimate_month_asin` " +
                        "ON `title_marketplace_estimate_month` (`asin`)",
                )
            }
        }

        /**
         * Version 7 keeps the storefront's own total alongside the converted
         * one in the marketplace overview snapshot. The columns are nullable:
         * existing snapshots have no native total, so the Detail table can fall
         * back to the workbook instead of treating an old row as a zero month.
         * The next sync refreshes the current and previous months, which are
         * the only ones the Detail table shows.
         */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `marketplace_estimate_month` " +
                        "ADD COLUMN `nativeAmount` REAL",
                )
                db.execSQL(
                    "ALTER TABLE `marketplace_estimate_month` " +
                        "ADD COLUMN `nativeOrderAmount` REAL",
                )
                db.execSQL(
                    "ALTER TABLE `marketplace_estimate_month` " +
                        "ADD COLUMN `nativePagesReadAmount` REAL",
                )
            }
        }

        /**
         * Version 8 records how long the last successful run took so the
         * cooldown can be armed when the run ends and still keep the full
         * minimum-interval cadence. Existing rows default to zero: their
         * cooldown keeps the old full-interval wait until the next successful
         * run rewrites it.
         */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `sync_state` " +
                        "ADD COLUMN `lastSyncDurationMs` INTEGER NOT NULL DEFAULT 0",
                )
            }
        }

        /**
         * Version 10 adds the daily settlement watermark and the per-month
         * estimate settlement table. Both start empty: the next sync performs
         * the one-time final pass over the history already stored.
         */
        val MIGRATION_8_10 = object : Migration(8, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `sync_state` " +
                        "ADD COLUMN `dailySettledThrough` TEXT",
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `estimate_month_state` (
                        `month` TEXT NOT NULL,
                        `settledAt` INTEGER,
                        PRIMARY KEY(`month`)
                    )
                    """.trimIndent(),
                )
            }
        }

        /**
         * Version 9 was built once by an abandoned revision and left a
         * `lastEstimateFetchAt` gate column behind. A database from that build
         * must still open, so its sync state is copied into the current shape
         * and the gate column is dropped. Nothing is lost: the gate timestamp
         * only controlled an estimate refresh that no longer exists.
         *
         * A version 9 database without that column is upgraded in place.
         */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val columns = mutableSetOf<String>()
                db.query("PRAGMA table_info(`sync_state`)").use { cursor ->
                    val name = cursor.getColumnIndexOrThrow("name")
                    while (cursor.moveToNext()) columns += cursor.getString(name)
                }

                if ("lastEstimateFetchAt" in columns) {
                    val watermark =
                        if ("dailySettledThrough" in columns) "`dailySettledThrough`" else "NULL"
                    db.execSQL(
                        """
                        CREATE TABLE `sync_state_new` (
                            `id` INTEGER NOT NULL,
                            `lastSyncAt` INTEGER,
                            `lastSyncDurationMs` INTEGER NOT NULL,
                            `oldestDayFetched` TEXT,
                            `newestDayFetched` TEXT,
                            `backfillComplete` INTEGER NOT NULL,
                            `backfillNext` TEXT,
                            `dailySettledThrough` TEXT,
                            `monthlySeedDone` INTEGER NOT NULL,
                            `lastMonthlySyncAt` INTEGER,
                            `schemaVersion` INTEGER NOT NULL,
                            PRIMARY KEY(`id`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        INSERT INTO `sync_state_new` (
                            `id`, `lastSyncAt`, `lastSyncDurationMs`,
                            `oldestDayFetched`, `newestDayFetched`,
                            `backfillComplete`, `backfillNext`,
                            `dailySettledThrough`, `monthlySeedDone`,
                            `lastMonthlySyncAt`, `schemaVersion`
                        )
                        SELECT
                            `id`, `lastSyncAt`, `lastSyncDurationMs`,
                            `oldestDayFetched`, `newestDayFetched`,
                            `backfillComplete`, `backfillNext`,
                            $watermark, `monthlySeedDone`,
                            `lastMonthlySyncAt`, `schemaVersion`
                        FROM `sync_state`
                        """.trimIndent(),
                    )
                    db.execSQL("DROP TABLE `sync_state`")
                    db.execSQL("ALTER TABLE `sync_state_new` RENAME TO `sync_state`")
                } else if ("dailySettledThrough" !in columns) {
                    db.execSQL(
                        "ALTER TABLE `sync_state` " +
                            "ADD COLUMN `dailySettledThrough` TEXT",
                    )
                }
            }
        }

        /**
         * Version 11 adds the one-day marketplace snapshots and their per-day
         * fetch markers. Both start empty: the next sync backfills every day
         * that has activity, newest first.
         */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `marketplace_estimate_day` (
                        `date` TEXT NOT NULL,
                        `marketplace` TEXT NOT NULL,
                        `currency` TEXT NOT NULL,
                        `amount` REAL NOT NULL,
                        `orderAmount` REAL NOT NULL,
                        `pagesReadAmount` REAL NOT NULL,
                        `nativeAmount` REAL,
                        `nativeOrderAmount` REAL,
                        `nativePagesReadAmount` REAL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`date`, `marketplace`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_marketplace_estimate_day_date` " +
                        "ON `marketplace_estimate_day` (`date`)",
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `royalty_day_state` (
                        `date` TEXT NOT NULL,
                        `fetchedAt` INTEGER NOT NULL,
                        `finalizedAt` INTEGER,
                        `settledAt` INTEGER,
                        PRIMARY KEY(`date`)
                    )
                    """.trimIndent(),
                )
            }
        }

        /**
         * Version 12 rebuilds the monthly marketplace snapshot from the
         * one-day rows for every month that has daily coverage. Monthly
         * `marketplaceOverviewV2` requests are no longer made; the derived
         * rows are what the Month dashboard and its pies read from now on.
         */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    DELETE FROM `marketplace_estimate_month`
                    WHERE `month` IN (
                        SELECT DISTINCT substr(`date`, 1, 7)
                        FROM `marketplace_estimate_day`
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO `marketplace_estimate_month` (
                        `month`, `marketplace`, `currency`, `amount`,
                        `orderAmount`, `pagesReadAmount`, `nativeAmount`,
                        `nativeOrderAmount`, `nativePagesReadAmount`, `updatedAt`
                    )
                    SELECT substr(`date`, 1, 7), `marketplace`, MAX(`currency`),
                           SUM(`amount`), SUM(`orderAmount`),
                           SUM(`pagesReadAmount`), SUM(`nativeAmount`),
                           SUM(`nativeOrderAmount`),
                           SUM(`nativePagesReadAmount`), MAX(`updatedAt`)
                    FROM `marketplace_estimate_day`
                    GROUP BY substr(`date`, 1, 7), `marketplace`
                    """.trimIndent(),
                )
            }
        }

        /**
         * Version 13 adds the daily converted per-title estimates used to rank
         * the Visual carousel by summed daily royalties. The table starts
         * empty; the current month's next sync (or archive replay) fills it.
         */
        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `title_estimate_day` (
                        `date` TEXT NOT NULL,
                        `asin` TEXT NOT NULL,
                        `format` TEXT NOT NULL,
                        `currency` TEXT NOT NULL,
                        `orderRoyalty` REAL NOT NULL,
                        `pagesReadRoyalty` REAL NOT NULL,
                        `totalRoyalty` REAL NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`date`, `asin`, `format`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_title_estimate_day_date` " +
                        "ON `title_estimate_day` (`date`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_title_estimate_day_asin` " +
                        "ON `title_estimate_day` (`asin`)",
                )
            }
        }

        /**
         * Version 14 repurposes `estimate_month_state` for the daily title
         * settlement. Older rows marked the removed monthly marketplace
         * overview as settled; clear them so every old month is settled with
         * daily granularity once.
         */
        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DELETE FROM `estimate_month_state`")
            }
        }

        /**
         * Version 15 keeps the free-promotion Sales Rank alongside the paid one.
         * Existing rows are marked unchecked so the next sync fetches their full
         * history once and fills the free rank without losing the stored paid
         * rank.
         */
        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `title_bsr` ADD COLUMN `bestFreeRank` INTEGER")
                db.execSQL("ALTER TABLE `title_bsr` ADD COLUMN `bestFreeDate` TEXT")
                db.execSQL("UPDATE `title_bsr` SET `fetchedAt` = 0")
            }
        }

        /**
         * Version 16 adds per-day Log workbook fetch markers. The table starts
         * empty: the next sync checks the recent unfinalized window once, then
         * each day is left alone until the 65-day settlement pass.
         */
        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `log_day_state` (
                        `date` TEXT NOT NULL,
                        `fetchedAt` INTEGER NOT NULL,
                        `finalizedAt` INTEGER,
                        `settledAt` INTEGER,
                        PRIMARY KEY(`date`)
                    )
                    """.trimIndent(),
                )
            }
        }

        /**
         * Version 17 adds precomputed view snapshots. Existing databases have
         * history in the source tables; the first launch after migration seeds
         * the empty snapshot table from that data, so no history is lost and the
         * views can switch to one-shot snapshot reads.
         */
        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `summary_snapshot` (
                        `kind` TEXT NOT NULL,
                        `computedAt` INTEGER NOT NULL,
                        `payload` TEXT NOT NULL,
                        PRIMARY KEY(`kind`)
                    )
                    """.trimIndent(),
                )
            }
        }

        /**
         * Version 18 keeps the last Author Central Sales Rank check timestamp
         * so rank fetching can be limited to once every 24 hours. Existing
         * databases start unchecked, so the next sync performs one check.
         */
        val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `sync_state` ADD COLUMN `lastRankCheckAt` INTEGER",
                )
            }
        }

        /**
         * Version 19 records successful completion of each monthly title-estimate
         * request family, so a later catch-up can tell a month that was never
         * fetched from one that simply retained its earlier snapshot. Existing
         * rows are marked as legacy-complete at the migration timestamp rather
         * than re-fetching all historical months on upgrade.
         */
        val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `title_estimate_sync_state` (
                        `month` TEXT NOT NULL,
                        `titleDailyFetchedAt` INTEGER,
                        `titleMarketplaceFetchedAt` INTEGER,
                        PRIMARY KEY(`month`)
                    )
                    """.trimIndent(),
                )
                val legacyCompleteAt = System.currentTimeMillis()
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `title_estimate_sync_state`
                        (`month`, `titleDailyFetchedAt`)
                    SELECT DISTINCT substr(`date`, 1, 7), $legacyCompleteAt
                    FROM `title_estimate_day`
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `title_estimate_sync_state`
                        (`month`, `titleMarketplaceFetchedAt`)
                    SELECT DISTINCT `month`, $legacyCompleteAt
                    FROM `title_marketplace_estimate_month`
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    UPDATE `title_estimate_sync_state`
                    SET `titleMarketplaceFetchedAt` = $legacyCompleteAt
                    WHERE `titleMarketplaceFetchedAt` IS NULL
                        AND `month` IN (
                            SELECT DISTINCT `month` FROM `title_marketplace_estimate_month`
                        )
                    """.trimIndent(),
                )
            }
        }

        fun build(context: Context): EmbersDatabase =
            Room.databaseBuilder(context.applicationContext, EmbersDatabase::class.java, NAME)
                .addMigrations(
                    MIGRATION_1_2,
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_10,
                    MIGRATION_9_10,
                    MIGRATION_10_11,
                    MIGRATION_11_12,
                    MIGRATION_12_13,
                    MIGRATION_13_14,
                    MIGRATION_14_15,
                    MIGRATION_15_16,
                    MIGRATION_16_17,
                    MIGRATION_17_18,
                    MIGRATION_18_19,
                )
                .build()
    }
}
