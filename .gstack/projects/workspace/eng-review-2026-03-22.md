# Engineering Review Summary - Old Keep

**Date:** 2026-03-22
**Branch:** master
**Status:** Issues found - awaiting CEO review

---

## Completion Summary

| Section | Status |
|---------|--------|
| **Step 0: Scope Challenge** | Scope updated: Android 13+ only, recurring reminders moved to P1 |
| **Architecture Review** | 11 issues resolved |
| **Code Quality Review** | 7 issues resolved |
| **Test Review** | 33 paths identified, all need tests (0% covered) |
| **Performance Review** | 2 issues resolved |
| **TODOS.md updates** | 4 items proposed |
| **Failure modes** | 3 critical gaps flagged |

---

## Architecture Decisions (11)

| # | Decision | Choice |
|---|----------|--------|
| 1 | Android version targeting | Android 13+ only (API 33+) |
| 2 | Sync trigger | On app open only |
| 3 | Notification permission | Lazy request + settings deep-link |
| 4 | Delete behavior | Hard delete with confirmation |
| 5 | Conflict resolution | Last-write-wins (timestamp) |
| 6 | Import format | Parse both JSON + HTML |
| 7 | Theme system | Dynamic color + manual toggle |
| 8 | Testing strategy | Full unit coverage |
| 9 | Sync error handling | Persistent UI state + retry |
| 10 | Text formatting | Plain text only |
| 11 | Image support | None |

## Code Quality Decisions (7)

| # | Decision | Choice |
|---|----------|--------|
| 12 | Async | Kotlin Coroutines + Flow |
| 13 | DI | Hilt |
| 14 | Package structure | Feature-based |
| 15 | UUID generation | `UUID.randomUUID()` |
| 16 | String limits | Title 200 (enforce), content 20K (enforce) |
| 17 | Error boundaries | Catch + UI state + retry |
| 18 | Lists | Paging 3 + Flow caching |

## Test Coverage Diagram

```\nCOVERAGE: 0/33 paths tested (0%)\n\nCode paths: 0/22 (0%)\nUser flows: 0/11 (0%)\n\nCRITICAL GAPS:\n- ReminderScheduler: Alarm failure has no error boundary test\n- DriveSyncManager: Sync failure has no UI state test\n- Permission flow: No test for denial → settings deep link\n```\n

## Performance Decisions (2)

| # | Decision | Choice |
|---|----------|--------|
| 19 | List rendering | Paging 3 + Flow caching |
| 20 | Image handling | No image support |

---

## NOT in Scope

| Feature | Status | Rationale |
|---------|--------|-----------|
| Location reminders | P3 | High complexity, low usage |
| Background periodic sync | P3 | Adds battery/complexity |
| Full rich text | Indefinite | Conflicts with "zero fluff" |
| Snooze | Skipped | Not valuable enough |

---

## TODOs Proposed

1. **Location-based reminders (P3)** - Geofencing for place-based reminders
2. **Background periodic sync (P3)** - Auto-sync every X minutes
3. **Markdown-style lists (P2)** - Bullet points, numbered lists
4. **Recurring reminders (P1)** - **ELEVATED** - daily/weekly/monthly must be in v1

---

## Next Steps

- [ ] Run `/plan-ceo-review` - Significant product change (recurring reminders elevated to P1)
- [ ] Implement with full test coverage
- [ ] Run `/ship` when ready
