package io.orrery.android

import androidx.compose.ui.test.*
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.orrery.android.data.OrreryDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exercises the real Compose navigation, register/catalogue/issue workflow
 * and immutable issue-time student identity on a clean API 36 emulator.
 */
@RunWith(AndroidJUnit4::class)
class LibraryWorkflowUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun studentCanBeRegisteredAndIssuedLoanKeepsOriginalClassAndSection() {
        compose.onNodeWithContentDescription("ORRERY library logo").assertExists()

        // Register a student with the required class and section.
        tapTab("Students")
        compose.onNodeWithText("Register student").performClick()
        compose.onNodeWithText("Student ID / Admission number").performTextInput("ST-EMULATOR-001")
        closeSoftKeyboard()
        compose.onNodeWithText("Student full name").performTextInput("Emulator Student")
        closeSoftKeyboard()
        compose.onNodeWithText("Class (e.g. Class 8, Nursery)").performTextInput("Class 8")
        closeSoftKeyboard()
        compose.onNodeWithText("Section (e.g. A, B)").performTextInput("B")
        closeSoftKeyboard()
        compose.onNodeWithText("Save student").performClick()
        waitForText("Emulator Student")

        // A non-matching catalogue search must not filter the issue picker.
        tapTab("Catalogue")
        compose.onNodeWithText("Search title, author, ISBN, shelf…").performTextInput("no matching title")
        closeSoftKeyboard()
        compose.onNodeWithText("Add title").performClick()
        compose.onNodeWithText("ISBN").performTextInput("9780306406157")
        closeSoftKeyboard()
        compose.onNodeWithText("Title").performTextInput("Emulator Smoke Book")
        closeSoftKeyboard()
        compose.onNodeWithText("Author").performTextInput("Test Author")
        closeSoftKeyboard()
        compose.onNodeWithText("Save").performClick()

        // Issue the book using the independent, unfiltered picker streams.
        tapTab("Circulation")
        compose.onNodeWithText("Issue a book").performClick()
        compose.onNodeWithText("Select an available book").performClick()
        compose.onNodeWithText("Emulator Smoke Book · 1 available").performClick()
        compose.onNodeWithText("Select a student with class and section").performClick()
        compose.onNodeWithText("Emulator Student · Class 8 / B").performClick()
        compose.onNodeWithText("Issue").performClick()
        waitForText("Emulator Smoke Book")
        compose.onNodeWithText("Emulator Student").assertExists()
        assertStudentPlacement("Class 8", "B")

        // Exercise the real Room query for a live, active overdue fine.
        val database = OrreryDatabase.get(
            InstrumentationRegistry.getInstrumentation().targetContext
        )
        val issuedRow = runBlocking {
            withContext(Dispatchers.IO) {
                database.dao().loans("All", "Emulator Student", LocalDate.now().toString())
                    .first().single()
            }
        }
        runBlocking {
            withContext(Dispatchers.IO) {
                val entity = database.dao().loan(issuedRow.id)
                    ?: error("The issued test loan was not saved")
                database.dao().updateLoan(
                    entity.copy(dueOn = LocalDate.now().minusDays(3).toString())
                )
            }
        }
        // Assert the source-of-truth Room calculation before waiting for the UI observer.
        val accruedLoan = runBlocking {
            withContext(Dispatchers.IO) {
                database.dao().loans("Overdue", "Emulator Student", LocalDate.now().toString())
                    .first().single()
            }
        }
        assertEquals("Three overdue days at ₹5/day should accrue ₹15", 1_500L, accruedLoan.outstandingFinePaise)
        waitForText("₹15.00", substring = true)
        assertEquals(
            "The dashboard balance must include active overdue fines",
            1_500L,
            runBlocking { withContext(Dispatchers.IO) { database.dao().outstandingFinePaise(LocalDate.now().toString()) } }
        )

        // Change the student's current placement after issue.
        tapTab("Students")
        waitForContentDescription("Edit student Emulator Student")
        compose.onNodeWithContentDescription("Edit student Emulator Student").performClick()
        waitForText("Edit student")
        waitForTag("student-class-input")
        compose.onNodeWithTag("student-class-input").performTextReplacement("Class 9")
        closeSoftKeyboard()
        waitForTag("student-section-input")
        compose.onNodeWithTag("student-section-input").performTextReplacement("C")
        closeSoftKeyboard()
        compose.onNodeWithText("Save changes").performClick()
        assertStudentPlacement("Class 9", "C")

        // The open loan keeps its original snapshot, and the active student
        // cannot be archived while that loan is still open.
        compose.onNodeWithContentDescription("Archive Emulator Student").assertIsNotEnabled()
        tapTab("Circulation")
        compose.onNodeWithText("Emulator Student").assertExists()
        assertStudentPlacement("Class 8", "B")

        // Fine settlement is available only after return; partial payments reduce the balance.
        compose.onNodeWithContentDescription("Return Emulator Smoke Book").performClick()
        waitForText("RETURNED")
        compose.onNodeWithContentDescription("Settle fine Emulator Smoke Book").performClick()
        compose.onNodeWithText("Payment amount (INR)").performTextClearance()
        closeSoftKeyboard()
        compose.onNodeWithText("Payment amount (INR)").performTextInput("5.00")
        closeSoftKeyboard()
        compose.onNodeWithText("Note (optional)").performTextInput("Partial payment")
        closeSoftKeyboard()
        compose.onNodeWithText("Record payment").performClick()
        waitForText("Payment recorded")
        val afterPayment = runBlocking {
            withContext(Dispatchers.IO) {
                database.dao().loans("All", "Emulator Student", LocalDate.now().toString())
                    .first().single()
            }
        }
        assertEquals("A ₹5 payment should be recorded", 500L, runBlocking {
            withContext(Dispatchers.IO) { database.dao().paidFine(issuedRow.id) }
        })
        assertEquals("The remaining balance should be ₹10", 1_000L, afterPayment.outstandingFinePaise)
        assertEquals("The original assessed fine stays ₹15", 1_500L, afterPayment.finePaise)

        // Verify the previously broken Crimson preset persists to the real Room database.
        openSystemSettings()
        compose.onNodeWithText("Crimson").performClick()
        compose.onNodeWithText("Save settings").performClick()
        // The Snackbar is emitted only after the ViewModel coroutine has
        // committed the settings transaction. Avoid blocking the Compose/UI
        // thread with runBlocking inside waitUntil while that coroutine runs.
        waitForText("Settings saved")
        assertEquals(
            "Crimson must be persisted in Room",
            "crimson",
            runBlocking { withContext(Dispatchers.IO) { database.dao().setting("accent") } }
        )
    }

    private fun assertStudentPlacement(className: String, section: String) {
        compose.onNodeWithText(className, substring = true).assertExists()
        val expanded = compose.onAllNodesWithText("$className · Section $section", substring = true)
            .fetchSemanticsNodes().isNotEmpty()
        val compact = compose.onAllNodesWithText("$className · $section", substring = true)
            .fetchSemanticsNodes().isNotEmpty()
        if (!expanded && !compact) {
            compose.onNodeWithText(className, substring = true).assertExists()
            compose.onNodeWithText(section, useUnmergedTree = true).assertExists()
        }
    }

    private fun tapTab(label: String) {
        // NavigationBar and NavigationRail expose destination captions as text;
        // the icon content description is not a stable selector across Material 3 versions.
        compose.onAllNodesWithText(label, useUnmergedTree = true).onLast().performClick()
    }

    private fun openSystemSettings() {
        val settingsButton = compose.onAllNodesWithContentDescription("System settings")
            .fetchSemanticsNodes()
        if (settingsButton.isNotEmpty()) {
            compose.onNodeWithContentDescription("System settings").performClick()
        } else {
            // On wide windows, System is a persistent rail destination rather than a top-bar action.
            tapTab("System")
        }
    }

    private fun waitForText(value: String, substring: Boolean = false) {
        try {
            compose.waitUntil(timeoutMillis = 30_000) {
                compose.onAllNodesWithText(value, substring = substring).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (failure: Throwable) {
            val semantics = runCatching {
                compose.onRoot(useUnmergedTree = true).printToString()
            }.getOrElse { "Unable to capture Compose semantics: ${it.message}" }
            throw AssertionError(
                "Timed out waiting for UI text '$value' (substring=$substring).\nCurrent Compose semantics tree:\n$semantics",
                failure
            )
        }
    }

    private fun waitForTag(value: String) {
        try {
            compose.waitUntil(timeoutMillis = 30_000) {
                compose.onAllNodesWithTag(value).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (failure: Throwable) {
            val semantics = runCatching {
                compose.onRoot(useUnmergedTree = true).printToString()
            }.getOrElse { "Unable to capture Compose semantics: ${it.message}" }
            throw AssertionError(
                "Timed out waiting for Compose test tag '$value'.\nCurrent Compose semantics tree:\n$semantics",
                failure
            )
        }
    }

    private fun waitForContentDescription(value: String) {
        try {
            compose.waitUntil(timeoutMillis = 30_000) {
                compose.onAllNodesWithContentDescription(value).fetchSemanticsNodes().isNotEmpty()
            }
        } catch (failure: Throwable) {
            val semantics = runCatching {
                compose.onRoot(useUnmergedTree = true).printToString()
            }.getOrElse { "Unable to capture Compose semantics: ${it.message}" }
            throw AssertionError(
                "Timed out waiting for content description '$value'.\nCurrent Compose semantics tree:\n$semantics",
                failure
            )
        }
    }
}
