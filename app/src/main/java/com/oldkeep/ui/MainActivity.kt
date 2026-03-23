package com.oldkeep.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.oldkeep.ui.screens.NoteListScreen
import com.oldkeep.ui.theme.OldKeepTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            OldKeepTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    NoteListScreen(
                        notes = emptyList(), // TODO: Load from database
                        onAddNote = {
                            // TODO: Navigate to note editor
                        },
                        onNoteClick = { noteId ->
                            // TODO: Navigate to note editor with noteId
                        }
                    )
                }
            }
        }
    }
}
