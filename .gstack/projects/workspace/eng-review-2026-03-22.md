# Engineering Review - Old Keep

**Date:** 2026-03-22 (Round 2 - Post-CEO Review)
**Branch:** master
**Status:** Ready to implement

---

## Completion Summary (CEO Review)

| Section | Status |
|---------|--------|
| **Mode** | SELECTIVE EXPANSION |
| **System Audit** | Greenfield, no existing code |
| **Step 0** | Approach B selected (P1+P2 + expansions) |
| **Section 1 (Arch)** | 3 issues resolved |
| **Section 2 (Errors)** | 8 error paths mapped, all rescued |
| **Section 3 (Security)** | 2 issues (OAuth storage, import) |
| **Section 4 (Data/UX)** | 4 edge cases mapped |
| **Sections 5-10** | N/A (greenfield) |

---

## Final Scope (P1)

### Core Features
- Notes CRUD (all fields optional: title, content, reminder)
- Recurring reminders (daily/weekly/monthly)
- One-time reminders
- Keep import (JSON + HTML, one-by-one, skip non-text)
- Drive backup/restore (on app open, last-write-wins)
- Full-text search (Room FTS)
- Light/dark theme + dynamic color toggle
- Pull-to-refresh sync
- Auto-save (5s debounce)
- Empty state illustration
- Delete with undo toast (3s)
- Sync status in footer

### Architecture Decisions
| Decision | Choice |
|----------|--------|
| Target SDK | Android 13+ (API 33+) |
| Async | Coroutines + Flow |
| DI | Hilt |
| Packages | Feature-based |
| Local DB | Room (SQLite) |
| Sync | Drive API (JSON) |
| Reminders | AlarmManager |
| OAuth | EncryptedSharedPreferences |
| Debounce | 500ms (+ button), 5s (auto-save) |

### Error Handling
| Method | Failure | Rescue | User Sees |
|--------|---------|--------|-----------|
| NoteDao.insert() | SQLiteException | Toast | "Save failed" |
| ReminderScheduler.schedule() | Permission denied | Settings deep-link | Toast + button |
| ReminderScheduler.schedule() | AlarmManager unavailable | Toast + retry | "Reminder failed" |
| DriveSyncManager.backup() | Network/Quota/API | Toast + retry | "Sync failed — retry" |
| DriveSyncManager.backup() | Auth expired | Re-auth flow | Re-authenticate prompt |
| NoteImportParser | Parse failure | Toast | "Import failed" or "Some notes failed" |

**Critical gaps: 0** (all rescued)

### Edge Cases Handled
- Double-tap on "+" → Debounced (500ms)
- Auto-save → 5s after last keystroke
- Pull-to-refresh during edit → Save then sync
- Timezone change → Follows user (Android handles)

### NOT in Scope (P1)
- Location-based reminders (P3)
- Background periodic sync (P3)
- Full rich text (indefinite)
- Snooze (skipped)
- Share intent (P2)
- Home screen widget (P2)
- Haptic feedback (skipped)
- Conflict UI (P2)

---

## Test Coverage Plan

**33 code paths identified:**
- NoteDao: CRUD operations (4)
- ReminderScheduler: Schedule, cancel, permission, failure (4)
- DriveSyncManager: Backup, restore, conflict, failure (4)
- NoteImportParser: JSON parse, HTML parse, format detect (3)
- ReminderReceiver: Valid intent, invalid intent (2)
- NoteViewModel: Create, edit, delete, sync, search (5)
- User flows: Permission, sync, import, notification (4)
- Edge cases: Double-tap, debounce, timezone, offline (7)

**Critical gaps to test:**
- Alarm failure → toast + retry
- Sync failure → toast + retry
- Permission denial → settings deep-link

---

## Next Steps

1. Run `/plan-eng-review` — Lock in implementation details
2. Implement with full test coverage
3. Run `/ship` when ready

---

## CEO Review Decisions Log

| # | Proposal | Decision | Reasoning |
|---|----------|----------|-----------|
| 1 | Pull-to-refresh | ACCEPTed P1 | Standard mobile pattern |
| 2 | Sync status footer | ACCEPTED P1 | Trust feature |
| 3 | Undo toast delete | ACCEPTED P1 | Prevents data loss |
| 4 | Empty state | ACCEPTED P1 | First impressions |
| 5 | Auto-save | ACCEPTED P1 | Reliability thesis |
| 6 | Search | ACCEPTED P1 | Room FTS is trivial |
| 7 | Share intent | DEFERRED P2 | Complex flow |
| 8 | Widget | DEFERRED P2 | Maintenance burden |
| 9 | Conflict UI | DEFERRED P2 | Last-write-wins OK |
| 10 | Haptics | SKIPPED | Gimmick |
