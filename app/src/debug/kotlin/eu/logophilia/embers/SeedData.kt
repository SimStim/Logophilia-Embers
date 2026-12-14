package eu.logophilia.embers

import android.content.Context
import eu.logophilia.embers.data.EmbersRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Debug-only bootstrap. Real installs start empty and fill through sync; the
 * debug build imports the captured workbooks so the log can be developed
 * against real data. The release variant supplies a no-op implementation.
 */
object SeedData {

    private val FILES = listOf(
        "seed/lifetime.xlsx",
        "seed/month-2025-12.xlsx",
        "seed/month-2026-12.xlsx",
    )

    suspend fun importIfEmpty(context: Context, repository: EmbersRepository) {
        if (repository.countDays() > 0) return
        withContext(Dispatchers.IO) {
            for (file in FILES) {
                val stream = runCatching { context.assets.open(file) }.getOrNull() ?: continue
                stream.use { repository.ingest(it) }
            }
        }
    }
}
