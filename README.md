# Quickcal

One-tap preset events for the phone's calendar, in Material 3 Expressive. Package `dev.quickcal`.

Public transport trips are read from the Google Maps website in a hidden browser view, with no API key.
That is unofficial: if Google changes the page, `Transit.kt` needs updating.

`m3e/` is vendored from material-3-expressive-qt.

```bash
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

Screen tests write screenshots to `app/build/screens/`.
