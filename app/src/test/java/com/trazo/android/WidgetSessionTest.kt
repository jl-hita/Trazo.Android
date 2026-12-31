package com.trazo.android

import com.trazo.android.data.model.SessionView
import com.trazo.android.data.model.WeekView
import com.trazo.android.widget.widgetSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class WidgetSessionTest {
    private fun session(id: String, date: String?, status: String = "Planned", order: Int = 0) =
        SessionView(id, 1, date, null, id, 60, status, emptyList(), null, order)
    private fun week(vararg sessions: SessionView, locked: Boolean = false) = WeekView("p", 1, null, null, "", null, sessions.toList(), locked)
    private val today = LocalDate.of(2026, 3, 4)

    @Test fun `names the next one from today, else the one left behind`() {
        assertEquals("b", widgetSession(week(session("a", "2026-03-02"), session("c", "2026-03-06"), session("b", "2026-03-04")), today)?.id)
        assertEquals("a", widgetSession(week(session("a", "2026-03-02"), session("b", "2026-03-04", "Completed")), today)?.id)
    }

    @Test fun `says nothing without a usable week`() {
        assertNull(widgetSession(null, today))
        assertNull(widgetSession(week(session("a", "2026-03-04"), locked = true), today))
        assertNull(widgetSession(week(session("a", "2026-03-04", "Completed")), today))
    }
}
