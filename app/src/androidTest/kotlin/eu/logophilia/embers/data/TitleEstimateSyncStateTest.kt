package eu.logophilia.embers.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import eu.logophilia.embers.data.db.EmbersDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TitleEstimateSyncStateTest {

    private lateinit var db: EmbersDatabase
    private lateinit var repository: EmbersRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, EmbersDatabase::class.java).build()
        repository = EmbersRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `title estimate completion timestamps are stored independently`() = runBlocking {
        repository.markTitleDailyFetched("2026-09", 100L)
        repository.markTitleMarketplaceFetched("2026-09", 200L)

        val state = repository.titleEstimateSyncStates().getValue("2026-09")
        assertEquals(100L, state.titleDailyFetchedAt)
        assertEquals(200L, state.titleMarketplaceFetchedAt)
    }

    @Test
    fun `updating one title estimate family preserves the other timestamp`() = runBlocking {
        repository.markTitleDailyFetched("2026-09", 100L)
        repository.markTitleMarketplaceFetched("2026-09", 200L)
        repository.markTitleDailyFetched("2026-09", 300L)

        val state = repository.titleEstimateSyncStates().getValue("2026-09")
        assertEquals(300L, state.titleDailyFetchedAt)
        assertEquals(200L, state.titleMarketplaceFetchedAt)
    }
}
