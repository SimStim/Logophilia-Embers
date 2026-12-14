package eu.logophilia.embers

import android.content.Context
import eu.logophilia.embers.data.EmbersRepository

/**
 * Release installs never ship sales data. Sync fills the database instead.
 */
object SeedData {
    suspend fun importIfEmpty(context: Context, repository: EmbersRepository) = Unit
}
