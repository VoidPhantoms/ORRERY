package io.orrery.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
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
}
