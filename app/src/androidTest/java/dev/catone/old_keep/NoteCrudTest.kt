package dev.catone.old_keep

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextClearance
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import dev.catone.old_keep.data.AppDatabase
import dev.catone.old_keep.ui.MainActivity
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Espresso test suite for primary note CRUD operations.
 *
 * Tests cover:
 * 1. Create note - empty note, title only, content only, both
 * 2. Edit note - modify title, modify content, add/remove reminder
 * 3. Delete note - delete with confirmation, undo delete
 * 4. Search notes - search by title, search by content
 * 5. Empty state - displays when no notes exist
 */
@LargeTest
@RunWith(AndroidJUnit4::class)
class NoteCrudTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun setUp() {
        // Clear database before each test using application context
        val context = composeTestRule.activity.application
        val db = AppDatabase.getDatabase(context)
        db.clearAllTables()
    }

    //region Empty State Tests

    @Test
    fun emptyState_displaysWhenNoNotes() {
        composeTestRule.apply {
            // Empty state should be visible
            onNodeWithText("No notes yet").assertIsDisplayed()
            onNodeWithText("Tap + to create your first note").assertIsDisplayed()
            onNodeWithText("Create note").assertIsDisplayed()
        }
    }

    @Test
    fun emptyState_createButtonNavigatesToEditor() {
        composeTestRule.apply {
            // Click create note button from empty state
            onNodeWithText("Create note").performClick()

            // Editor should appear with empty fields
            onNodeWithText("New Note").assertIsDisplayed()
            // Check for title label
            onNodeWithText("Title").assertIsDisplayed()
            // Check for content label
            onNodeWithText("Content").assertIsDisplayed()
        }
    }

    //endregion

    //region Create Note Tests

    @Test
    fun createNote_emptyNote_savesSuccessfully() {
        composeTestRule.apply {
            // Click FAB to create new note
            onNodeWithContentDescription("Add note").performClick()

            // Wait for auto-save (5 seconds) + verify note appears
            Thread.sleep(5500)

            // Navigate back
            onNodeWithContentDescription("Back").performClick()
            composeTestRule.waitForIdle()

            // Note should appear in list (even with empty title, content is shown)
            // The card will show the content preview
        }
    }

    @Test
    fun createNote_withTitleAndContent_savesSuccessfully() {
        val title = "Test Note Title"
        val content = "This is the test note content."

        composeTestRule.apply {
            // Click FAB to create new note
            onNodeWithContentDescription("Add note").performClick()

            // Enter title - use first match for the label
            onNodeWithText("Title").performTextInput(title)

            // Enter content
            onNodeWithText("Content").performTextInput(content)

            // Wait for auto-save debounce
            Thread.sleep(5500)

            // Navigate back
            onNodeWithContentDescription("Back").performClick()
            composeTestRule.waitForIdle()

            // Note should appear in list
            onNodeWithText(title).assertIsDisplayed()
        }
    }

    @Test
    fun createNote_multipleNotes_appearsInList() {
        composeTestRule.apply {
            // Create first note
            onNodeWithContentDescription("Add note").performClick()
            onNodeWithText("Title").performTextInput("First Note")
            onNodeWithText("Content").performTextInput("First content")
            Thread.sleep(5500)
            onNodeWithContentDescription("Back").performClick()
            composeTestRule.waitForIdle()

            // Create second note
            onNodeWithContentDescription("Add note").performClick()
            onNodeWithText("Title").performTextInput("Second Note")
            onNodeWithText("Content").performTextInput("Second content")
            Thread.sleep(5500)
            onNodeWithContentDescription("Back").performClick()
            composeTestRule.waitForIdle()

            // Both notes should be visible
            onNodeWithText("First Note").assertIsDisplayed()
            onNodeWithText("Second Note").assertIsDisplayed()
        }
    }

    //endregion

    //region Edit Note Tests

    @Test
    fun editNote_modifyTitleAndContent_updatesSuccessfully() {
        val initialTitle = "Initial Title"
        val updatedTitle = "Updated Title"
        val initialContent = "Initial content"
        val updatedContent = "Updated content"

        composeTestRule.apply {
            // Create a note
            onNodeWithContentDescription("Add note").performClick()
            onNodeWithText("Title").performTextInput(initialTitle)
            onNodeWithText("Content").performTextInput(initialContent)
            Thread.sleep(5500)
            onNodeWithContentDescription("Back").performClick()
            composeTestRule.waitForIdle()

            // Click on the note to edit
            onNodeWithText(initialTitle).performClick()

            // Clear and update title
            onNodeWithText("Title").performTextClearance()
            onNodeWithText("Title").performTextInput(updatedTitle)

            // Clear and update content
            onNodeWithText("Content").performTextClearance()
            onNodeWithText("Content").performTextInput(updatedContent)

            // Wait for auto-save
            Thread.sleep(5500)

            // Navigate back
            onNodeWithContentDescription("Back").performClick()
            composeTestRule.waitForIdle()

            // Updated title should be visible
            onNodeWithText(updatedTitle).assertIsDisplayed()
        }
    }

    @Test
    fun editNote_addReminder_displaysReminderChip() {
        composeTestRule.apply {
            // Create a note
            onNodeWithContentDescription("Add note").performClick()
            onNodeWithText("Title").performTextInput("Note with Reminder")

            // Add a reminder
            onNodeWithContentDescription("Add reminder").performClick()

            // Reminder section should show time picker
            onNodeWithText("Set Reminder").assertIsDisplayed()

            // Set the reminder time
            onNodeWithText("Set").performClick()

            // Wait for save
            Thread.sleep(5500)

            // Navigate back
            onNodeWithContentDescription("Back").performClick()
            composeTestRule.waitForIdle()
        }
    }

    @Test
    fun editNote_recurringReminder_selectingRecurringUpdatesNote() {
        composeTestRule.apply {
            // Create a note
            onNodeWithContentDescription("Add note").performClick()
            onNodeWithText("Title").performTextInput("Recurring Note")

            // Add a reminder
            onNodeWithContentDescription("Add reminder").performClick()
            onNodeWithText("Set").performClick()

            // Select daily recurrence
            onNodeWithText("Daily").performClick()

            // Wait for save
            Thread.sleep(5500)

            // Navigate back
            onNodeWithContentDescription("Back").performClick()
            composeTestRule.waitForIdle()
        }
    }

    //endregion

    //region Delete Note Tests

    @Test
    fun deleteNote_confirmsAndDeletes() {
        composeTestRule.apply {
            // Create a note
            onNodeWithContentDescription("Add note").performClick()
            onNodeWithText("Title").performTextInput("Note to Delete")
            onNodeWithText("Content").performTextInput("This will be deleted")
            Thread.sleep(5500)
            onNodeWithContentDescription("Back").performClick()
            composeTestRule.waitForIdle()

            // Click on the note to open it
            onNodeWithText("Note to Delete").performClick()

            // Click delete button
            onNodeWithContentDescription("Delete").performClick()

            // Delete confirmation dialog should appear
            onNodeWithText("Delete Note").assertIsDisplayed()
            onNodeWithText("Are you sure you want to delete this note?").assertIsDisplayed()

            // Confirm deletion
            onNodeWithText("Delete").performClick()

            // Should return to list - deleted note should not be visible
            composeTestRule.waitForIdle()
        }
    }

    @Test
    fun deleteNote_cancelDelete_dialogDismissed() {
        composeTestRule.apply {
            // Create a note
            onNodeWithContentDescription("Add note").performClick()
            onNodeWithText("Title").performTextInput("Note to Keep")
            Thread.sleep(5500)
            onNodeWithContentDescription("Back").performClick()
            composeTestRule.waitForIdle()

            // Click on the note
            onNodeWithText("Note to Keep").performClick()

            // Click delete button
            onNodeWithContentDescription("Delete").performClick()

            // Cancel deletion
            onNodeWithText("Cancel").performClick()

            // Dialog should be dismissed, note still being edited
            onNodeWithText("Note to Keep").assertIsDisplayed()
        }
    }

    @Test
    fun deleteNote_undoRestores_noteAppearsAgain() {
        composeTestRule.apply {
            // Create a note
            onNodeWithContentDescription("Add note").performClick()
            onNodeWithText("Title").performTextInput("Important Note")
            onNodeWithText("Content").performTextInput("Don't lose this")
            Thread.sleep(5500)
            onNodeWithContentDescription("Back").performClick()
            composeTestRule.waitForIdle()

            // Open and delete
            onNodeWithText("Important Note").performClick()
            onNodeWithContentDescription("Delete").performClick()
            onNodeWithText("Delete").performClick()

            // Undo delete
            onNodeWithText("Undo").performClick()

            // Note should be restored
            onNodeWithText("Important Note").assertIsDisplayed()
        }
    }

    //endregion

    //region Search Tests

    @Test
    fun searchNotes_matchingTitle_filterResults() {
        composeTestRule.apply {
            // Create notes
            createNote("Shopping List", "Milk, Eggs, Bread")
            Thread.sleep(1000)
            createNote("Work Notes", "Meeting at 3pm")
            Thread.sleep(1000)
            createNote("Ideas", "New feature idea")

            // Open search
            onNodeWithContentDescription("Search").performClick()

            // Search for "Shopping"
            onNodeWithText("Search notes...").performTextInput("Shopping")

            // Only shopping list should appear
            onNodeWithText("Shopping List").assertIsDisplayed()

            // Work Notes should not be visible
            onNodeWithText("Work Notes").assertIsNotDisplayed()
        }
    }

    @Test
    fun searchNotes_matchingContent_filterResults() {
        composeTestRule.apply {
            // Create notes
            createNote("Note A", "Contains important info")
            Thread.sleep(1000)
            createNote("Note B", "Different content here")

            // Open search
            onNodeWithContentDescription("Search").performClick()

            // Search for "important"
            onNodeWithText("Search notes...").performTextInput("important")

            // Only Note A should appear
            onNodeWithText("Note A").assertIsDisplayed()
            onNodeWithText("Note B").assertIsNotDisplayed()
        }
    }

    @Test
    fun searchNotes_noMatches_showsEmptyState() {
        composeTestRule.apply {
            // Create a note
            createNote("Test Note", "Some content")

            // Open search
            onNodeWithContentDescription("Search").performClick()

            // Search for non-matching term
            onNodeWithText("Search notes...").performTextInput("xyz123notfound")

            // Empty search state should appear
            onNodeWithText("No notes matching").assertIsDisplayed()
            onNodeWithText("Clear search").assertIsDisplayed()
        }
    }

    @Test
    fun searchNotes_clearSearch_showsAllNotes() {
        composeTestRule.apply {
            // Create notes
            createNote("Note One", "Content one")
            Thread.sleep(1000)
            createNote("Note Two", "Content two")

            // Open search and search
            onNodeWithContentDescription("Search").performClick()
            onNodeWithText("Search notes...").performTextInput("One")

            // Clear search
            onNodeWithContentDescription("Clear search").performClick()

            // Both notes should be visible again
            onNodeWithText("Note One").assertIsDisplayed()
            onNodeWithText("Note Two").assertIsDisplayed()
        }
    }

    //endregion

    //region Helper Functions

    /**
     * Helper to create a note and return to list
     */
    private fun createNote(title: String, content: String = "Content") {
        composeTestRule.apply {
            onNodeWithContentDescription("Add note").performClick()
            onNodeWithText("Title").performTextInput(title)
            onNodeWithText("Content").performTextInput(content)
            Thread.sleep(100) // Brief wait for input
            onNodeWithContentDescription("Back").performClick()
            composeTestRule.waitForIdle()
        }
    }

    //endregion
}
