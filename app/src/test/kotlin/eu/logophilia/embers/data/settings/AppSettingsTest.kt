package eu.logophilia.embers.data.settings

import org.junit.Assert.assertFalse
import org.junit.Test

class AppSettingsTest {

    @Test
    fun `automatic sync on start is off by default`() {
        assertFalse(AppSettings().autoSyncOnStart)
    }
}
