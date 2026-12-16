package eu.logophilia.embers.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class DefaultViewTest {

    @Test
    fun `current default views parse by name`() {
        DefaultView.entries.forEach { view ->
            assertEquals(view, parseDefaultView(view.name))
        }
    }

    @Test
    fun `legacy Home names map to the Month views`() {
        assertEquals(DefaultView.MONTH_DETAIL, parseDefaultView("HOME_DETAIL"))
        assertEquals(DefaultView.MONTH_VISUAL, parseDefaultView("HOME_VISUAL"))
        assertEquals(DefaultView.LOGS, parseDefaultView("LOGS"))
    }

    @Test
    fun `removed Sync and Settings defaults fall back to Month Detail`() {
        assertEquals(DefaultView.MONTH_DETAIL, parseDefaultView("SYNC"))
        assertEquals(DefaultView.MONTH_DETAIL, parseDefaultView("SETTINGS"))
        assertEquals(DefaultView.MONTH_DETAIL, parseDefaultView(null))
    }
}
