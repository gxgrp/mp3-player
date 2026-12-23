# MP3 Player

Plays the music stored on an Android phone (Android 14 or later), and keeps playing in the background.

- Lists every song on the phone by title, leaving out call and voice recordings. Tap one to play it and the songs after it; **Shuffle** plays them all in random order.
- Search by title, artist or album. It ignores case, full-width vs half-width letters, and hiragana vs katakana.
- Keeps playing with the screen off or in another app, with controls in the notification and on the lock screen.
- Earphone buttons work, wired or Bluetooth: one press plays or pauses, two skip to the next song, three go back. Change what two and three presses do, or turn any of them off, in Settings.
- Pauses when the earphones are unplugged or disconnected (can be turned off), and for calls.
- Settings (the gear icon) for playback speed, sleep timer, skipping silence, sort order, hiding short sounds, light or dark theme, and language.
- Updates itself from this repository's GitHub releases: it checks once a day when opened, and installs when you tap Update.
- Skips a file it can't play.
- Shows English, Chinese, Japanese or Korean, following the phone's language. You can also pick one in the app's settings.

Plays MP3, M4A/AAC, OGG/Opus and WAV and FLAC files.

## Build

JDK 17 or later and the Android SDK (platform 36):

```
./gradlew assembleRelease
```

The APK is `app/build/outputs/apk/release/app-release.apk`, signed with the debug key unless `MP3PLAYER_KEYSTORE`, `MP3PLAYER_KEYSTORE_PASSWORD`, `MP3PLAYER_KEY_ALIAS` and `MP3PLAYER_KEY_PASSWORD` are set.

Pushing a `v*` tag builds a signed APK and publishes it as a GitHub release.
