# CEO Plan Review - Old Keep

**Date:** 2026-03-22
**Branch:** master
**Mode:** SELECTIVE EXPANSION
**Status:** In Progress

---

## Vision

### 10x Check
What if this wasn't just a Keep replacement, but the definitive "reliable reminders" app? The 10x version would include smart scheduling (AI suggests optimal reminder times), cross-platform sync (iOS, web), and voice input. But for v1, "boring and reliable" is the right thesis.

### Platonic Ideal
The ideal state: Users open the app, their notes are there, reminders fire exactly on time, and they never think about "sync" or "backup" because it just works. The app feels like a mechanical keyboard — tactile, reliable, zero friction.

---

## Scope Decisions (Selective Expansion Ceremony)

| # | Proposal | Effort | Decision | Reasoning |
|---|----------|--------|----------|-----------|
| 1 | Pull-to-refresh sync | S | **ACCEPTED** | Standard mobile pattern, 15 min |
| 2 | Sync status in footer | S | **ACCEPTED** | Trust feature, not just UX |
| 3 | Undo toast on delete | S | **ACCEPTED** | Prevents catastrophic accidents |
| 4 | Empty state illustration | S | **ACCEPTED** | First impressions matter |
| 5 | Auto-save on change | M | **ACCEPTED** | "Reliability" thesis requires no data loss |
| 6 | Full-text search | S | **ACCEPTED** | Room FTS is trivial, users need it at 20+ notes |
| 7 | Share intent | M | **DEFERRED to P2** | Complex flow (share → edit → save) |
| 8 | Home screen widget | M | **DEFERRED to P2** | Separate lifecycle, refresh logic |
| 9 | Conflict UI | M | **DEFERRED to P2** | Last-write-wins is fine for v1 |
| 10 | Haptic feedback | S | **SKIPPED** | Gimmick for productivity tool |

---

## Accepted Scope (added to P1)

- Pull-to-refresh sync trigger
- "Last synced" timestamp in footer (never top — avoids UI reflow)
- Confirmation toast on delete with 3s undo
- Empty state illustration when no notes
- Auto-save draft on every change
- Full-text search via Room FTS

---

## Deferred to P2

- Share intent support (complex flow)
- Home screen widget (maintenance burden)
- Conflict resolution UI (last-write-wins is sufficient for v1)
- Markdown-style lists (plain text ships faster)
- Background periodic sync (on-app-open is reliable)
- Location-based reminders (high complexity)

---

## Skipped

- Haptic feedback (gimmick for target user)
- Full rich text (indefinite — conflicts with "zero fluff")
- Snooze functionality (not valuable enough)

---

## Implementation Approach

**Selected:** Approach B — "Migration-Ready P1+P2"

Notes + recurring reminders + Keep import + themes + Drive backup/restore + reordering + sticky grid + all accepted expansions.

**Effort:** L (human: ~1 week / CC+gstack: ~3 hours)
**Risk:** Medium (Drive API, conflict resolution)

---

## Next Steps

1. Proceed to Architecture Review (Section 1)
2. Complete remaining CEO review sections
3. Run /plan-eng-review to lock in technical details
4. Implement with full test coverage
