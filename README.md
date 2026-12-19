<h1 align="center">Quickcal</h1>

<p align="center">
  <b>One-tap preset events for your phone's calendar.</b><br>
  Android app in Material 3 Expressive. Package <code>dev.quickcal</code>.
</p>

<p align="center">
  <img src="docs/images/home.png" width="250" alt="Quickcal's home screen: a grid of preset events such as Breakfast, Lunch, Dinner and Gym, each with a plus button">
  <img src="docs/images/new-event.png" width="250" alt="Adding a Dinner event: start now or pick a time, a length, who it is with, and an Add button">
  <img src="docs/images/edit-preset.png" width="250" alt="Editing the Dinner preset: its name, length, location, description and the fields it fills in">
</p>

## Features

- **Preset events** you add to the calendar in one tap.
- **Launcher shortcuts.** Choose them in Settings, then long-press the app's icon or put one on the home screen.
- **Transit trips.** Public transport trips are read from the Google Maps website in a hidden browser view, with no API key.
- **Place suggestions** in address and location boxes, also without a key.
- **A small model that learns on the phone** orders the suggestions and fills in what it is nearly sure of. Fields hold several values, one from a dropdown, or a piece of text.
- **"Calendar default" reminders** copy what recent events in that calendar have, since Android doesn't say what a calendar's default is.

## Things to know

- **Transit is unofficial.** If Google changes the Maps page, `Transit.kt` needs updating.
- **Place suggestions send what you type to Google** (`PlaceSearch.kt`).

## Build

```bash
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

Screen tests write screenshots to `app/build/screens/`.

## Code map

| File | What it does |
|---|---|
| `Transit.kt` | Reads transit trips from the Google Maps website |
| `Shortcuts.kt` | Launcher shortcuts chosen in Settings |
| `PlaceSearch.kt` | Google Maps place suggestions |
| `Guesser.kt` | The on-phone model that orders suggestions |
| `CalendarRepo.usualAlerts` | The "Calendar default" reminder guess |
| `m3e/` | Vendored from [material-3-expressive-qt](https://github.com/FarPrince/material-3-expressive-qt) |

## License

GPL-3.0-or-later. See [LICENSE](LICENSE).
