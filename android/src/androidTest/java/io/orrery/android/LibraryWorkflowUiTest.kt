package io.orrery.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.orrery.android.data.OrreryDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exercises the real Compose navigation, register/catalogue/issue workflow
 * and immutable issue-time student identity on a clean API 35 emulator.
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
        compose.onNodeWithText("Student full name").performTextInput("Emulator Student")
        compose.onNodeWithText("Class (e.g. Class 8, Nursery)").performTextInput("Class 8")
        compose.onNodeWithText("Section (e.g. A, B)").performTextInput("B")
        compose.onNodeWithText("Save student").performClick()
        waitForText("Emulator Student")

        // A non-matching catalogue search must not filter the issue picker.
        tapTab("Catalogue")
        compose.onNodeWithText("Search catalogue").performTextInput("no matching title")
        compose.onNodeWithText("Add book").performClick()
        compose.onNodeWithText("ISBN").performTextInput("9780306406157")
        compose.onNodeWithText("Title").performTextInput("Emulator Smoke Book")
        compose.onNodeWithText("Author").performTextInput("Test Author")
        compose.onNodeWithText("Save").performClick()

        // Issue the book using the independent, unfiltered picker streams.
        tapTab("Circulation")
        compose.onNodeWithText("Issue book").performClick()
        compose.onNodeWithText("Select an available book").performClick()
        compose.onNodeWithText("Emulator Smoke Book · 1 available").performClick()
        compose.onNodeWithText("Select a student with class and section").performClick()
        compose.onNodeWithText("Emulator Student · Class 8 / B").performClick()
        compose.onNodeWithText("Issue").performClick()
        waitForText("Emulator Smoke Book")
        compose.onNodeWithText("Emulator Student").assertExists()
        compose.onNodeWithText("Class 8 · Section B").assertExists()

        // Change the student's current placement after issue.
        tapTab("Students")
        compose.onNodeWithText("Emulator Student").performClick()
        compose.onNodeWithText("Class (e.g. Class 8, Nursery)").performTextClearance()
        compose.onNodeWithText("Class (e.g. Class 8, Nursery)").performTextInput("Class 9")
        compose.onNodeWithText("Section (e.g. A, B)").performTextClearance()
        compose.onNodeWithText("Section (e.g. A, B)").performTextInput("C")
        compose.onNodeWithText("Save changes").performClick()
        waitForText("Class 9 · Section C")

        // The open loan keeps its original snapshot, and the active student
        // cannot be archived while that loan is still open.
        compose.onNodeWithText("Archive").assertIsNotEnabled()
        tapTab("Circulation")
        compose.onNodeWithText("Emulator Student").assertExists()
        compose.onNodeWithText("Class 8 · Section B").assertExists()

        // Settings must persist to the real Room database, not merely change a selected chip.
        openSystemSettings()
        compose.onNodeWithText("Teal").performClick()
        compose.onNodeWithText("Save settings").performClick()
        val database = OrreryDatabase.get(
            InstrumentationRegistry.getInstrumentation().targetContext
        )
        compose.waitUntil(timeoutMillis = 15_000) {
            runBlocking {
                withContext(Dispatchers.IO) {
                    database.dao().setting("accent") == "teal"
                }
            }
        }
        assertEquals(
            "The accent should be persisted in Room",
            "teal",
            runBlocking { withContext(Dispatchers.IO) { database.dao().setting("accent") } }
        )
    }

    private fun tapTab(label: String) {
        compose.onNodeWithContentDescription(label).performClick()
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

    private fun waitForText(value: String) {
        compose.waitUntil(timeoutMillis = 15_000) {
            compose.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
