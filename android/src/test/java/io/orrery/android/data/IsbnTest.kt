package io.orrery.android.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IsbnTest {
    @Test fun `valid ISBN-10 and ISBN-13 checksums are accepted`() {
        assertTrue(LibraryValidation.isValidIsbn("0-306-40615-2"))
        assertTrue(LibraryValidation.isValidIsbn("978-0-306-40615-7"))
    }

    @Test fun `invalid checksum and malformed ISBN are rejected`() {
        assertFalse(LibraryValidation.isValidIsbn("0-306-40615-3"))
        assertFalse(LibraryValidation.isValidIsbn("9780306406158"))
        assertFalse(LibraryValidation.isValidIsbn("123"))
    }
}
