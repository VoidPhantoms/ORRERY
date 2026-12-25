package io.orrery.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class StudentPlacementTest {
    @Test
    fun trimsAndKeepsSchoolClassLabels() {
        assertEquals("Class 8", LibraryValidation.requiredStudentPlacement("  Class 8  ", "Class"))
        assertEquals("A", LibraryValidation.requiredStudentPlacement(" A ", "Section"))
        assertEquals("Nursery", LibraryValidation.requiredStudentPlacement("Nursery", "Class"))
    }

    @Test
    fun rejectsMissingOrOverlongPlacement() {
        assertThrows(IllegalArgumentException::class.java) {
            LibraryValidation.requiredStudentPlacement("  ", "Class")
        }
        assertThrows(IllegalArgumentException::class.java) {
            LibraryValidation.requiredStudentPlacement("A".repeat(41), "Section")
        }
    }

    @Test
    fun acceptsCrimsonAndLegacyAccentsForBackupRestore() {
        assertTrue(LibraryValidation.isSupportedAccent("crimson"))
        assertTrue(LibraryValidation.isSupportedAccent("teal"))
        assertTrue(LibraryValidation.isSupportedAccent("amber"))
        assertFalse(LibraryValidation.isSupportedAccent("neon"))
    }

    @Test
    fun trimsOptionalFieldsAndEnforcesLengths() {
        assertEquals("Aarav Sharma", LibraryValidation.requiredText(" Aarav Sharma ", "Student name", 120))
        assertEquals("student@example.org", LibraryValidation.optionalText(" student@example.org ", "Email", 254))
        assertThrows(IllegalArgumentException::class.java) {
            LibraryValidation.requiredText(" ", "Student name", 120)
        }
        assertThrows(IllegalArgumentException::class.java) {
            LibraryValidation.optionalText("x".repeat(41), "Phone", 40)
        }
    }
}
