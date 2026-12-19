# Play Console permission declarations (Play edition, `com.quiver.app.play`)

Paste these into App content → Sensitive permissions / App access / Data safety.

## Foreground service: location (`FOREGROUND_SERVICE_LOCATION`)
Quiver's Move feature records the user's run, walk, ride or hike. Recording must continue when the screen is off or the app is in the background, otherwise the route and distance would be lost. The user starts and stops recording; a persistent notification is shown the whole time. Location is used only for the recording and is stored only on the device.
_Video to attach:_ start a Move activity, lock the phone, show the notification, stop and save.

## Foreground service: data sync (`FOREGROUND_SERVICE_DATA_SYNC`)
Used while Quiver AI works on a request the user typed, so a started request can finish if the app is closed.

## Location (`ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`)
Core purpose of Move: route, distance, pace and elevation of the user's activity. Requested when the user starts a recording.

## Physical activity (`ACTIVITY_RECOGNITION`)
Counts steps and detects when the user starts or stops walking, running or riding, to log activities and show step totals.

## Full-screen intent (`USE_FULL_SCREEN_INTENT`)
Calendar reminders can be set to "ring" like an alarm or call, so a time-critical reminder appears over the lock screen. This is the main purpose of the calendar's alert style. The user chooses it per reminder. (Declare category: alarm / calendar reminders.)

## Exact alarms (`USE_EXACT_ALARM`)
Quiver is a calendar and reminder app: alerts must fire at the exact minute the user set. Inexact alarms would make reminders late.

## Ignore battery optimisations (`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`) — see note
Used once to ask the user to let reminders and activity recording run reliably on phones whose battery managers stop background work. **Play often rejects this permission.** If the review pushes back, remove it from the Play build and use the settings shortcut `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`, which needs no permission.

## Record audio (`RECORD_AUDIO`)
Voice input for Quiver AI and for dictating notes. Audio is turned into text by the phone's speech recogniser and is not stored by Quiver.

## Health Connect (`WRITE_*`)
Optional. Writes the user's Move activities (distance, steps, calories, route, exercise sessions) to Health Connect only after the user turns it on. Quiver does not read other apps' health data.

## Notifications, Bluetooth, boot, wake lock
Standard: reminders and recording notification; reading a heart-rate monitor the user connects; rescheduling alarms after reboot; keeping the CPU awake during recording.

## Data safety form answers
- Does the app collect or share user data? **Collect: no. Share: no.** Data stays on the device. (Quiver has no server. Third-party services listed in the privacy policy receive only map tile coordinates, currency codes, or a search query the user asks for. Say "No" to collection because nothing is transmitted to the developer; if the review disagrees, declare Approximate location and Search queries as "processed ephemerally, not collected".)
- Is data encrypted in transit? Yes (HTTPS).
- Can users request deletion? Yes: delete inside the app or uninstall; there is no server copy.
- Backups: Android Auto Backup is on (user's own Google account). Mention in the privacy policy (done).

## Other App content answers
- Ads: **No.**
- App access: all features available without an account.
- Content rating: no user-generated content shared with others, no violence or mature content (expect Everyone).
- Target audience: 13+ / adults.
- Government app / financial features / health app: not a medical device. Choose "Health & Fitness" only as a category, no medical claims.
