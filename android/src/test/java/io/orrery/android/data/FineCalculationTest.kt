package io.orrery.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class FineCalculationTest {
    @Test fun `returning on due date has no fine`() {
        val due = LocalDate.parse("2026-01-10")
        assertEquals(0L, LibraryValidation.finePaise(due, due, 500))
    }

    @Test fun `overdue fine is calendar days times paise`() {
        val due = LocalDate.parse("2026-01-10")
        val returned = LocalDate.parse("2026-01-13")
        assertEquals(1500L, LibraryValidation.finePaise(due, returned, 500))
    }

    @Test fun `negative daily rate is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            LibraryValidation.finePaise(LocalDate.parse("2026-01-10"), LocalDate.parse("2026-01-13"), -1)
        }
    }
}
