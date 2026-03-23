# Changelog

All notable changes to this project will be documented in this file.

## [0.1.0.0] - 2026-03-22

### Added
- Initial Android project structure
- Room database with Note entity and DAO
- AlarmManager-based reminder scheduling
- Notification receiver for time-based reminders
- Hilt dependency injection setup
- Material 3 / Jetpack Compose UI foundation
- Unit test framework with mock DAO tests
- Android 13+ (API 33+) target

### Design Decisions
- Plain text notes only (no images, no rich text)
- All fields optional (title, content, reminder)
- Recurring reminders support (daily/weekly/monthly)
- Dynamic color (Material You) with manual toggle
- Local-first with Drive JSON backup
