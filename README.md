# Quickcal

One-tap preset events for the phone's calendar, in Material 3 Expressive. Package `dev.quickcal`.

Public transport trips are read from the Google Maps website in a hidden browser view, with no API key.
That is unofficial: if Google changes the page, `Transit.kt` needs updating.

Trips are written like the events Google Maps itself puts in a calendar: "Take transit from A to B", one line per
ride, private. Its "View source" link can't be set through Android's calendar, so the directions link ends the
description.

Address and location boxes show Google Maps' suggestions, also without a key; what you type in them is sent to
Google (`PlaceSearch.kt`).

Fields hold several values, one from a dropdown, or a piece of text. A small model that learns on the phone
orders the suggestions and fills in what it is nearly sure of (`Guesser.kt`).

"Calendar default" reminders copy what recent events in that calendar have, since Android doesn't say what a
calendar's default is (`CalendarRepo.usualAlerts`).

`m3e/` is vendored from material-3-expressive-qt.

```bash
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

Screen tests write screenshots to `app/build/screens/`.
