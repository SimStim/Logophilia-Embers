package eu.logophilia.embers.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ActivityDayEntity::class,
        ActivityMonthEntity::class,
        RoyaltyDayEntity::class,
        RoyaltyMonthEntity::class,
        SummaryMonthEntity::class,
        SummaryCurrencyEntity::class,
        TitleEntity::class,
        SyncStateEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class EmbersDatabase : RoomDatabase() {
    abstract fun activityDao(): ActivityDao
    abstract fun royaltyDao(): RoyaltyDao
    abstract fun summaryDao(): SummaryDao
    abstract fun titleDao(): TitleDao
    abstract fun syncStateDao(): SyncStateDao

    companion object {
        private const val NAME = "embers.db"

        fun build(context: Context): EmbersDatabase =
            Room.databaseBuilder(context.applicationContext, EmbersDatabase::class.java, NAME)
                .build()
    }
}
