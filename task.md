We are creating a mobile android application with functionality similar to Google Keep before their latest update.

Functionality required:

- Connect to one of user's google accounts
- Create text notes
- Create notification per note. Notification could be time or location based. When setting up a notification it should offer a type - time or location.
  - If location - choose location on google map, store GPS coordinates, start a background service that updatrs current location every 3 minutes, if current location is within 300 meters of coordinates - send a notification.
  - If time based - choose time and date, allow recurring (daily, weekly, every X (day|week|month)). Start background service, when time is equal to reminder - send a notification.
- Text notes and their reminders should be stored in cloud. Option 1 - in google drive, in json format. Option 2 - in Google sheets document.
- Application should have an optin to import existing text notes and (ideally) reminders from current Google Keep.
- Application should visually support light and dark color schemes (inherited from device is ok)
- There should be an option to re-order notes taken manually, by default they should be order by time created in descending order.
- Probably main interface should show notes like sticky notes, with text content (truncated at 1000 chars) and if reminder is set - show it on main interface, on sticky note card.
