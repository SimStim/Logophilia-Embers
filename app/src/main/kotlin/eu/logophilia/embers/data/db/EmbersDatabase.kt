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
        TitleMarketplaceEstimateMonthEntity::class,
        SummaryMonthEntity::class,
        SummaryCurrencyEntity::class,
        TitleEntity::class,
        TitleBsrEntity::class,
        SyncStateEntity::class,
    ],
    version = 8,
    exportSchema = true,
)
abstract class EmbersDatabase : RoomDatabase() {
    abstract fun activityDao(): ActivityDao
    abstract fun royaltyDao(): RoyaltyDao
    abstract fun royaltyEstimateDao(): RoyaltyEstimateDao
    abstract fun marketplaceEstimateDao(): MarketplaceEstimateDao
    abstract fun titleMarketplaceEstimateDao(): TitleMarketplaceEstimateDao
    abstract fun summaryDao(): SummaryDao
    abstract fun titleDao(): TitleDao
    abstract fun titleBsrDao(): TitleBsrDao
    abstract fun syncStateDao(): SyncStateDao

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
         * cooldown can be armed when the run ends and still keep the hourly
         * cadence. Existing rows default to zero: their cooldown keeps the old
         * full-interval wait until the next successful run rewrites it.
         */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `sync_state` " +
                        "ADD COLUMN `lastSyncDurationMs` INTEGER NOT NULL DEFAULT 0",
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
                )
                .build()
    }
}
