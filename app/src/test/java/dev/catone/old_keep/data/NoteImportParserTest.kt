package dev.catone.old_keep.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Unit tests for NoteImportParser.
 * Tests cover: parseJson(), parseHtml(), parseZip(), detectFormat(), recurrence parsing
 */
class NoteImportParserTest {

    private val parser = NoteImportParser()

    @Test
    fun parseJson_withEmptyNotes_returnsEmptyList() = runBlocking {
        // Given empty JSON
        val json = """{"notes": []}"""
        val inputStream = ByteArrayInputStream(json.toByteArray())

        // When parsing
        val notes = parser.parseJson(inputStream)

        // Then should return empty list
        assertEquals(0, notes.size)
    }

    @Test
    fun parseHtml_withEmptyHtml_returnsEmptyList() = runBlocking {
        // Given empty HTML
        val html = """<html><body></body></html>""".byteInputStream()
        val inputStream = ByteArrayInputStream("".toByteArray())

        // When parsing
        val notes = parser.parseHtml(inputStream)

        // Then should return empty list (no note containers)
        assertEquals(0, notes.size)
    }

    @Test
    fun parser_instantiates() {
        // Basic test that parser can be created
        assertNotNull(parser)
    }

    @Test
    fun parseJson_withMissingNotesField_returnsEmpty() = runBlocking {
        // Given JSON without "notes" field
        val json = """{"data": []}"""
        val inputStream = ByteArrayInputStream(json.toByteArray())

        // When parsing
        val notes = parser.parseJson(inputStream)

        // Then should return empty list
        assertEquals(0, notes.size)
    }

    @Test
    fun parseJson_withBlankNote_skipsBlankNotes() = runBlocking {
        // Given JSON with blank notes (both title and content empty)
        val json = """{"notes": [{"title": "", "text": ""}]}"""
        val inputStream = ByteArrayInputStream(json.toByteArray())

        // When parsing
        val notes = parser.parseJson(inputStream)

        // Then should skip blank notes
        assertEquals(0, notes.size)
    }

    @Test
    fun parseJson_withRecurringDailyReminder() = runBlocking {
        // Given JSON with a daily recurring reminder
        val json = """
            {
              "notes": [
                {
                  "title": "Test Note",
                  "text": "Content",
                  "createdTimestampUsec": 1612327200000000,
                  "updatedTimestampUsec": 1612327200000000,
                  "reminder": {
                    "trigger_time": "2024-01-15T10:30:00.000Z",
                    "recurrence": "RRULE:FREQ=DAILY;INTERVAL=1"
                  }
                }
              ]
            }
        """.trimIndent()
        val inputStream = ByteArrayInputStream(json.toByteArray())

        // When parsing
        val notes = parser.parseJson(inputStream)

        // Then should have note with recurrence
        assertEquals(1, notes.size)
        val note = notes[0]
        assertEquals("Test Note", note.title)
        assertNotNull(note.reminderTime)
        assertEquals("day", note.reminderRecurrenceUnit)
        assertEquals(1, note.reminderRecurrenceInterval?.toInt())
    }

    @Test
    fun parseJson_withRecurringWeeklyReminder() = runBlocking {
        // Given JSON with a weekly recurring reminder with interval 2
        val json = """
            {
              "notes": [
                {
                  "title": "Weekly Meeting",
                  "text": "Team sync",
                  "reminder": {
                    "trigger_time": "2024-01-15T10:00:00.000Z",
                    "recurrence": "RRULE:FREQ=WEEKLY;INTERVAL=2"
                  }
                }
              ]
            }
        """.trimIndent()
        val inputStream = ByteArrayInputStream(json.toByteArray())

        // When parsing
        val notes = parser.parseJson(inputStream)

        // Then should have note with weekly recurrence
        assertEquals(1, notes.size)
        val note = notes[0]
        assertEquals("Weekly Meeting", note.title)
        assertEquals("week", note.reminderRecurrenceUnit)
        assertEquals(2, note.reminderRecurrenceInterval?.toInt())
    }

    @Test
    fun parseJson_singleNoteObject_withoutNotesArray() = runBlocking {
        // Given a JSON representing a single Keep note (not wrapped in "notes" array)
        val json = """
            {
              "title": "Single Note",
              "textContent": "This is a single note object",
              "createdTimestampUsec": 1612327200000000,
              "userEditedTimestampUsec": 1612327200000000,
              "color": "RED"
            }
        """.trimIndent()
        val inputStream = ByteArrayInputStream(json.toByteArray())

        // When parsing
        val notes = parser.parseJson(inputStream)

        // Then should parse the single note
        assertEquals(1, notes.size)
        val note = notes[0]
        assertEquals("Single Note", note.title)
        assertEquals("This is a single note object", note.content)
        assertEquals("RED", note.color)
    }

    @Test
    fun parseJson_withRecurringMonthlyReminder() = runBlocking {
        // Given JSON with a monthly recurring reminder
        val json = """
            {
              "notes": [
                {
                  "title": "Monthly Bill",
                  "text": "Pay bill",
                  "reminder": {
                    "trigger_time": "2024-01-01T09:00:00.000Z",
                    "recurrence": "RRULE:FREQ=MONTHLY;INTERVAL=1"
                  }
                }
              ]
            }
        """.trimIndent()
        val inputStream = ByteArrayInputStream(json.toByteArray())

        // When parsing
        val notes = parser.parseJson(inputStream)

        // Then should have note with monthly recurrence
        assertEquals(1, notes.size)
        val note = notes[0]
        assertEquals("Monthly Bill", note.title)
        assertEquals("month", note.reminderRecurrenceUnit)
        assertEquals(1, note.reminderRecurrenceInterval?.toInt())
    }

    @Test
    fun parseJson_withSimpleReminder_noRecurrence() = runBlocking {
        // Given JSON with a simple (non-recurring) reminder
        val json = """
            {
              "notes": [
                {
                  "title": "One-time",
                  "text": "Task",
                  "reminder": {
                    "trigger_time": "2024-01-15T10:30:00.000Z"
                  }
                }
              ]
            }
        """.trimIndent()
        val inputStream = ByteArrayInputStream(json.toByteArray())

        // When parsing
        val notes = parser.parseJson(inputStream)

        // Then should have note with reminder but no recurrence
        assertEquals(1, notes.size)
        val note = notes[0]
        assertNotNull(note.reminderTime)
        assertNull(note.reminderRecurrenceInterval)
        assertNull(note.reminderRecurrenceUnit)
    }

    @Test
    fun parseJson_withInvalidRecurrence_returnsFallback() = runBlocking {
        // Given JSON with an invalid recurrence format
        val json = """
            {
              "notes": [
                {
                  "title": "Invalid",
                  "text": "Test",
                  "reminder": {
                    "trigger_time": "2024-01-15T10:30:00.000Z",
                    "recurrence": "INVALID_FORMAT"
                  }
                }
              ]
            }
        """.trimIndent()
        val inputStream = ByteArrayInputStream(json.toByteArray())

        // When parsing
        val notes = parser.parseJson(inputStream)

        // Then should have note but with null recurrence (safe fallback)
        assertEquals(1, notes.size)
        val note = notes[0]
        assertNotNull(note.reminderTime)
        assertNull(note.reminderRecurrenceInterval)
        assertNull(note.reminderRecurrenceUnit)
    }

    @Test
    fun parseJson_withListContent_createsMarkdownList() = runBlocking {
        // Given JSON with listContent (like from Google Keep)
        val json = """
            {
              "notes": [
                {
                  "title": "My List",
                  "listContent": [
                    {"text": "Item 1", "textHtml": "<p>Item 1</p>", "isChecked": false},
                    {"text": "Item 2", "textHtml": "<p>Item 2</p>", "isChecked": true},
                    {"text": "Item 3", "textHtml": "<p>Item 3</p>", "isChecked": false}
                  ]
                }
              ]
            }
        """.trimIndent()
        val inputStream = ByteArrayInputStream(json.toByteArray())

        // When parsing
        val notes = parser.parseJson(inputStream)

        // Then should create markdown-style list from text fields only
        assertEquals(1, notes.size)
        val note = notes[0]
        assertEquals("My List", note.title)
        assertEquals("- Item 1\n- Item 2\n- Item 3", note.content)
    }

    @Test
    fun parseJson_withListContent_ignoresTextHtmlAndIsChecked() = runBlocking {
        // Given JSON with listContent containing various textHtml and isChecked values
        val json = """
            {
              "notes": [
                {
                  "title": "Test",
                  "listContent": [
                    {"text": "Plain text", "textHtml": "<p><b>Bold</b></p>", "isChecked": false},
                    {"text": "Another item", "textHtml": "<p><i>Italic</i></p>", "isChecked": true}
                  ]
                }
              ]
            }
        """.trimIndent()
        val inputStream = ByteArrayInputStream(json.toByteArray())

        // When parsing
        val notes = parser.parseJson(inputStream)

        // Then should only use text fields, not textHtml or isChecked
        assertEquals(1, notes.size)
        val note = notes[0]
        assertEquals("- Plain text\n- Another item", note.content)
    }

    @Test
    fun parseJson_withEmptyListContent_skipsNote() = runBlocking {
        // Given JSON with listContent but all items have empty text
        val json = """
            {
              "notes": [
                {
                  "title": "",
                  "listContent": [
                    {"text": "", "textHtml": "<p></p>", "isChecked": false},
                    {"text": "   ", "textHtml": "<p> </p>", "isChecked": true}
                  ]
                }
              ]
            }
        """.trimIndent()
        val inputStream = ByteArrayInputStream(json.toByteArray())

        // When parsing
        val notes = parser.parseJson(inputStream)

        // Then should skip note (no visible content)
        assertEquals(0, notes.size)
    }

    @Test
    fun parseJson_withListContentAndTitle_usesBoth() = runBlocking {
        // Given JSON with both title and listContent
        val json = """
            {
              "notes": [
                {
                  "title": "Shopping List",
                  "listContent": [
                    {"text": "Milk", "textHtml": "<p>Milk</p>", "isChecked": false},
                    {"text": "Eggs", "textHtml": "<p>Eggs</p>", "isChecked": false},
                    {"text": "Bread", "textHtml": "<p>Bread</p>", "isChecked": true}
                  ]
                }
              ]
            }
        """.trimIndent()
        val inputStream = ByteArrayInputStream(json.toByteArray())

        // When parsing
        val notes = parser.parseJson(inputStream)

        // Then should preserve title and create markdown list content
        assertEquals(1, notes.size)
        val note = notes[0]
        assertEquals("Shopping List", note.title)
        assertEquals("- Milk\n- Eggs\n- Bread", note.content)
    }

    @Test
    fun parseJson_withListContentTakesPriorityOverTextContent() = runBlocking {
        // Given JSON with both listContent and textContent (listContent should take priority)
        val json = """
            {
              "notes": [
                {
                  "title": "Mixed",
                  "textContent": "This is plain text that should be ignored",
                  "listContent": [
                    {"text": "List item 1", "textHtml": "<p>List item 1</p>", "isChecked": false}
                  ]
                }
              ]
            }
        """.trimIndent()
        val inputStream = ByteArrayInputStream(json.toByteArray())

        // When parsing
        val notes = parser.parseJson(inputStream)

        // Then should use listContent, not textContent
        assertEquals(1, notes.size)
        val note = notes[0]
        assertEquals("- List item 1", note.content)
    }

    @Test
    fun parseZip_withListContentNotes() = runBlocking {
        // Given a ZIP containing a JSON file with listContent
        val json = """{"notes": [{"title": "List From Zip", "listContent": [{"text": "Alpha", "textHtml": "<p>Alpha</p>", "isChecked": false}, {"text": "Beta", "textHtml": "<p>Beta</p>", "isChecked": true}]}]}"""
        val zipBytes = createZipFile(mapOf("takeout/Keep/listnote.json" to json))

        val inputStream = ByteArrayInputStream(zipBytes)

        // When parsing
        val notes = parser.parse(inputStream)

        // Then should correctly parse listContent from ZIP
        assertEquals(1, notes.size)
        val note = notes[0]
        assertEquals("List From Zip", note.title)
        assertEquals("- Alpha\n- Beta", note.content)
    }

    @Test
    fun parseZip_withSingleJsonFile() = runBlocking {
        // Given a ZIP containing one JSON file with a note
        val jsonContent = """{"notes": [{"title": "ZIP Note", "text": "From ZIP", "reminder": {"trigger_time": "2024-01-15T10:30:00.000Z", "recurrence": "RRULE:FREQ=DAILY;INTERVAL=1"}}]}"""
        val zipBytes = createZipFile(mapOf("takeout/Keep/note.json" to jsonContent))

        val inputStream = ByteArrayInputStream(zipBytes)

        // When parsing
        val notes = parser.parse(inputStream)

        // Then should extract note from ZIP
        assertEquals(1, notes.size)
        val note = notes[0]
        assertEquals("ZIP Note", note.title)
        assertEquals("From ZIP", note.content)
        assertEquals("day", note.reminderRecurrenceUnit)
        assertEquals(1, note.reminderRecurrenceInterval?.toInt())
    }

    @Test
    fun parseZip_withMultipleJsonFiles() = runBlocking {
        // Given a ZIP containing multiple JSON files
        val json1 = """{"notes": [{"title": "Note 1", "text": "Content 1"}]}"""
        val json2 = """{"notes": [{"title": "Note 2", "text": "Content 2"}]}"""
        val zipBytes = createZipFile(mapOf(
            "takeout/Keep/notes1.json" to json1,
            "takeout/Keep/notes2.json" to json2
        ))

        val inputStream = ByteArrayInputStream(zipBytes)

        // When parsing
        val notes = parser.parse(inputStream)

        // Then should combine notes from all files
        assertEquals(2, notes.size)
        val titles = notes.map { it.title }.toSet()
        assertTrue(titles.containsAll(setOf("Note 1", "Note 2")))
    }

    @Test
    fun parseZip_withMixedHtmlAndJson() = runBlocking {
        // Given a ZIP containing both HTML and JSON files with different base names
        val json = """{"notes": [{"title": "JSON Note", "text": "JSON content"}]}"""
        val html = """
            <html>
            <body>
                <div class="note">
                    <h1>HTML Note</h1>
                    <p>HTML content</p>
                </div>
            </body>
            </html>
        """.trimIndent()
        val zipBytes = createZipFile(mapOf(
            "Takeout/Keep/note_a.json" to json,
            "Takeout/Keep/note_b.html" to html
        ))

        val inputStream = ByteArrayInputStream(zipBytes)

        // When parsing
        val notes = parser.parse(inputStream)

        // Then should parse both formats
        assertEquals(2, notes.size)
        val titles = notes.map { it.title }.toSet()
        assertTrue(titles.containsAll(setOf("JSON Note", "HTML Note")))
    }

    @Test
    fun parseZip_withNonJsonHtmlFiles_ignoresOtherFiles() = runBlocking {
        // Given a ZIP containing various file types
        val json = """{"notes": [{"title": "Valid", "text": "Note"}]}"""
        val other = "some random text file"
        val zipBytes = createZipFile(mapOf(
            "Takeout/Keep/notes.json" to json,
            "Takeout/Keep/readme.txt" to other,
            "Takeout/Keep/image.png" to "fake image data"
        ))

        val inputStream = ByteArrayInputStream(zipBytes)

        // When parsing
        val notes = parser.parse(inputStream)

        // Then should only parse JSON/HTML files
        assertEquals(1, notes.size)
        assertEquals("Valid", notes[0].title)
    }

    @Test
    fun parseZip_withInvalidZip_returnsEmptyList() = runBlocking {
        // Given a file that's not a valid ZIP (just random bytes)
        val data = "not a zip file".toByteArray()
        val inputStream = ByteArrayInputStream(data)

        // When parsing
        val notes = parser.parse(inputStream)

        // Then should return empty list
        assertEquals(0, notes.size)
    }

    @Test
    fun detectFormat_zipDetected() {
        // Given a ZIP file signature
        val zipHeader = byteArrayOf(0x50, 0x4B, 0x03, 0x04) + ByteArray(100) // PK\x03\x04
        val inputStream = ByteArrayInputStream(zipHeader)

        // When detecting format
        val format = parser.detectFormat(inputStream)

        // Then should detect as zip
        assertEquals("zip", format)
    }

    @Test
    fun detectFormat_jsonDetected() {
        // Given a JSON file starting with {
        val json = """{"notes": []}"""
        val inputStream = ByteArrayInputStream(json.toByteArray())

        // When detecting format
        val format = parser.detectFormat(inputStream)

        // Then should detect as json
        assertEquals("json", format)
    }

    @Test
    fun detectFormat_htmlDetected() {
        // Given an HTML file
        val html = "<!DOCTYPE html><html><body>Test</body></html>"
        val inputStream = ByteArrayInputStream(html.toByteArray())

        // When detecting format
        val format = parser.detectFormat(inputStream)

        // Then should detect as html
        assertEquals("html", format)
    }

    @Test
    fun parseZip_withTaskRecurrenceLink_setsReminderOnNote() = runBlocking {
        // Given a Keep note that has a task reference, and a Tasks.json with matching recurrence
        val keepJson = """{"notes": [{"title":"Recurring Note","textContent":"Test content","tasks":[{"id":"3ZJgOFplOveQG58V"}]}]}"""
        val tasksJson = """{
            "kind": "tasks#taskLists",
            "items": [{
                "recurrences": [{
                    "external_reference_task_id": "M1pKZ09GcGxPdmVRRzU4Vg",
                    "schedule": {
                        "first_instance_date": "2026-03-23T00:00:00Z",
                        "interval": { "daily": {}, "interval_multiplier": 1 },
                        "time_zone": "UTC"
                    },
                    "id": "TzU0YVpacnBmWHZiNHVYVg"
                }],
                "id": "listId"
            }]
        }"""
        val zipBytes = createZipFile(mapOf(
            "Takeout/Keep/note.json" to keepJson,
            "Takeout/Tasks/Tasks.json" to tasksJson
        ))
        val inputStream = ByteArrayInputStream(zipBytes)

        // When parsing
        val notes = parser.parse(inputStream)

        // Then should have one note with recurrence fields set from the schedule
        assertEquals(1, notes.size)
        val note = notes[0]
        assertEquals("Recurring Note", note.title)
        assertEquals("Test content", note.content)
        assertNotNull(note.reminderTime)
        // Expected timestamp for 2026-03-23T00:00:00Z
        val expectedTime = java.time.Instant.parse("2026-03-23T00:00:00Z").toEpochMilli()
        assertEquals(expectedTime, note.reminderTime)
        assertEquals("day", note.reminderRecurrenceUnit)
        assertEquals(1, note.reminderRecurrenceInterval)
    }

    @Test
    fun parseZip_withTaskButNoMatchingRecurrence_doesNotSetReminder() = runBlocking {
        // Given a Keep note with a task reference, but Tasks.json does not contain that task's recurrence
        val keepJson = """{"notes": [{"title":"Note","textContent":"Content","tasks":[{"id":"unknownTaskId"}]}]}"""
        val tasksJson = """{
            "kind": "tasks#taskLists",
            "items": [{
                "recurrences": [{
                    "external_reference_task_id": "M1pKZ09GcGxPdmVRRzU4Vg",
                    "schedule": {
                        "first_instance_date": "2026-03-23T00:00:00Z",
                        "interval": { "daily": {} },
                        "time_zone": "UTC"
                    }
                }]
            }]
        }"""
        val zipBytes = createZipFile(mapOf(
            "Takeout/Keep/note.json" to keepJson,
            "Takeout/Tasks/Tasks.json" to tasksJson
        ))
        val inputStream = ByteArrayInputStream(zipBytes)

        // When parsing
        val notes = parser.parse(inputStream)

        // Then note has no reminder set (because task ID not found in recurrence map)
        assertEquals(1, notes.size)
        val note = notes[0]
        assertNull(note.reminderTime)
        assertNull(note.reminderRecurrenceUnit)
        assertNull(note.reminderRecurrenceInterval)
    }

    @Test
    fun parseZip_withoutTasksJson_ignoresTaskFields() = runBlocking {
        // Given a Keep note with tasks but no Tasks.json in the zip
        val keepJson = """{"notes": [{"title":"Note","textContent":"Content","tasks":[{"id":"3ZJgOFplOveQG58V"}]}]}"""
        val zipBytes = createZipFile(mapOf(
            "Takeout/Keep/note.json" to keepJson
        ))
        val inputStream = ByteArrayInputStream(zipBytes)

        // When parsing
        val notes = parser.parse(inputStream)

        // Then note has no reminder (no recurrence map available)
        assertEquals(1, notes.size)
        val note = notes[0]
        assertNull(note.reminderTime)
        assertNull(note.reminderRecurrenceUnit)
        assertNull(note.reminderRecurrenceInterval)
    }

    // Helper function to create a ZIP file in memory
    private fun createZipFile(entries: Map<String, String>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, content) in entries) {
                val entry = ZipEntry(name)
                zos.putNextEntry(entry)
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    @Test
    fun parseZip_withTaskItemOverridesRecurrenceDate() = runBlocking {
        // Given: a Keep note with a task ID, and a Tasks.json that has both a recurrence (with first_instance_date)
        // and a task item (with scheduled_time.start that differs from the recurrence date)
        val rawTaskId = "abc"
        val encodedTaskId = "YWJj"
        // Recurrence date: 2024-01-15T10:00:00Z
        val recurrenceDate = "2024-01-15T10:00:00.000Z"
        val recurrenceTimestamp = 1705312800000L
        // Task item date: 2024-02-20T09:30:00Z
        val taskItemDate = "2024-02-20T09:30:00.000Z"
        val taskItemTimestamp = 1708421400000L

        val keepJson = """{"notes": [{"title": "Task Note", "textContent": "Content", "tasks": [{"id": "$rawTaskId"}]}]}"""
        val tasksJson = """{
            "kind": "tasks#taskLists",
            "items": [{
                "recurrences": [{
                    "external_reference_task_id": "$encodedTaskId",
                    "schedule": {
                        "first_instance_date": "$recurrenceDate",
                        "interval": { "daily": {}, "interval_multiplier": 1 },
                        "time_zone": "UTC"
                    }
                }],
                "items": [{
                    "task_recurrence_id": "$encodedTaskId",
                    "scheduled_time": [{ "start": "$taskItemDate", "current": true }],
                    "visibility": "VISIBLE"
                }]
            }]
        }"""

        val zipBytes = createZipFile(mapOf(
            "Takeout/Keep/note.json" to keepJson,
            "Takeout/Tasks/Tasks.json" to tasksJson
        ))
        val inputStream = ByteArrayInputStream(zipBytes)

        // When: parsing
        val notes = parser.parse(inputStream)

        // Then: should have one note with reminder time set from task item, not recurrence's first_instance_date
        assertEquals(1, notes.size)
        val note = notes[0]
        assertEquals("Task Note", note.title)
        assertEquals(taskItemTimestamp, note.reminderTime)
        assertEquals("day", note.reminderRecurrenceUnit)
        assertEquals(1, note.reminderRecurrenceInterval)
    }

//--------------------------------------------------
// Uncomment if you have a real takeout in your
// src/test/resources/test_data/takeout-4.zip
//--------------------------------------------------
//     @Test
//     fun parseRealTakeoutZipFile() = runBlocking {
//         // Given: the actual takeout-4.zip from test_data
//         val zipFile = File("src/test/resources/test_data/takeout-4.zip")
//         // Try alternative path if not found (relative to project root)
//         val zipFileAlt = File("test_data/takeout-4.zip")
//         val actualFile = if (zipFile.exists()) zipFile else if (zipFileAlt.exists()) zipFileAlt else null
// 
//         Assume.assumeTrue("Test ZIP file not found at $zipFile or $zipFileAlt", actualFile != null && actualFile.exists())
// 
//         val inputStream = FileInputStream(actualFile)
// 
//         // When: parsing the ZIP
//         val notes = parser.parse(inputStream)
// 
//         // Then: print results for debugging
//         println("Parsed ${notes.size} notes from takeout-4.zip")
//         notes.forEach { note ->
//             println("Note: title='${note.title}', content preview='${note.content.take(100)}', " +
//                     "hasReminder=${note.reminderTime != null}, " +
//                     "recurrence=${note.reminderRecurrenceUnit}/${note.reminderRecurrenceInterval}, " +
//                     "color=${note.color}, archived=${note.archived}")
//         }
// 
//         // Basic assertions: should have parsed at least some notes
//         assertTrue("Expected to parse at least some notes from real Takeout export", notes.isNotEmpty())
//     }
// 
//     @Test
//     fun parseRealTakeoutZipFile_withTasksJson() = runBlocking {
//         // Given: the actual takeout-4.zip which contains Tasks.json
//         val zipFile = File("src/test/resources/test_data/takeout-4.zip")
//         val zipFileAlt = File("test_data/takeout-4.zip")
//         val actualFile = if (zipFile.exists()) zipFile else if (zipFileAlt.exists()) zipFileAlt else null
// 
//         Assume.assumeTrue("Test ZIP file not found", actualFile != null && actualFile.exists())
// 
//         val inputStream = FileInputStream(actualFile)
// 
//         // When: parsing
//         val notes = parser.parse(inputStream)
// 
//         // Then: debug output
//         println("\n=== Takeout import results ===")
//         println("Total notes parsed: ${notes.size}")
//         println("Notes with reminders: ${notes.count { it.reminderTime != null }}")
//         println("Notes with task IDs linked: need to check encoding...")
// 
//         // Print some sample data about task ID mapping
//         // (We can't see rawTaskId after parsing, but we can check which notes got reminders)
//         notes.filter { it.reminderTime != null }.forEach { note ->
//             println("  - '${note.title.take(50)}' -> reminder at ${note.reminderTime}, recurrence: ${note.reminderRecurrenceUnit} x ${note.reminderRecurrenceInterval}")
//         }
// 
//         // Expect at least some notes to have reminders if Tasks.json recurrences match
//         // (This depends on whether the task ID encoding matches - we'll see in logs)
//     }
//-------------------------------------------------- 
}
