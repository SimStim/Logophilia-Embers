package eu.logophilia.embers.data

import eu.logophilia.embers.data.db.DayTitleRow
import eu.logophilia.embers.data.db.EmbersDatabase
import eu.logophilia.embers.data.kdp.ParsedReport
import java.io.InputStream
import kotlinx.coroutines.flow.Flow

data class LibrarySummary(
    val days: Int,
    val oldestDay: String?,
    val newestDay: String?,
    val titles: Int,
)

/**
 * Single entry point for the UI. Owns the database handle and the ingestor so
 * screens never touch Room directly.
 */
class EmbersRepository(val database: EmbersDatabase) {

    private val ingestor = ReportIngestor(database)

    fun observeDayTitles(): Flow<List<DayTitleRow>> = database.activityDao().observeDayTitles()

    fun observeMonths(): Flow<List<String>> = database.activityDao().observeMonths()

    suspend fun countDays(): Int = database.activityDao().countDays()

    suspend fun librarySummary(): LibrarySummary = LibrarySummary(
        days = database.activityDao().countDistinctDays(),
        oldestDay = database.activityDao().oldestDay(),
        newestDay = database.activityDao().newestDay(),
        titles = database.titleDao().count(),
    )

    suspend fun ingest(input: InputStream): ParsedReport = ingestor.ingest(input)
}
