# Old Keep

A "pre-update Keep" experience: notes with reliable time-based reminders, cloud backup, and zero fluff.

## Philosophy

- **It just works.** No AI, no recommendations, no tutorials.
- **Reliability over features.** Reminders must work.
- **Experienced users only.** No tutorial, ever.

## Features (P1)

- [x] Create/edit/delete notes (all fields optional)
- [x] Time-based reminders (one-time and recurring)
- [x] Google Keep import (JSON + HTML Takeout)
- [x] Light/dark theme + dynamic color toggle
- [x] Drive backup/restore (on app open)
- [x] Full-text search
- [x] Auto-save (5s debounce)
- [x] Pull-to-refresh sync
- [x] Empty state illustration
- [x] Delete with undo toast (3s)

## Deferred (P2/P3)

- [ ] Markdown-style lists (P2)
- [ ] Background periodic sync (P2)
- [ ] Share intent support (P2)
- [ ] Home screen widget (P2)
- [ ] Location-based reminders (P3)

## Tech Stack

- **Language:** Kotlin
- **Min SDK:** Android 13 (API 33+)
- **UI:** Jetpack Compose + Material 3
- **Database:** Room (SQLite)
- **DI:** Hilt
- **Reminders:** AlarmManager
- **Cloud:** Google Drive API

## Building

```bash
./gradlew assembleDebug
```

## Testing

```bash
./gradlew test
```

## Project Structure

```
app/src/main/java/com/oldkeep/
├── data/           # Room DAO, Note entity, Database
├── ui/             # Activities, Fragments, Compose UI
├── services/       # ReminderScheduler, DriveSync
└── receivers/      # Alarm broadcasts, Notifications
```

## License

TBD
