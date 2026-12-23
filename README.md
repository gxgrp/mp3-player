# MP3 Player

Plays the music stored on an Android phone (Android 7 or later), and keeps playing in the background.

- Lists every song on the phone by title, leaving out call and voice recordings. Tap one to play it and the songs after it; **Shuffle** plays them all in random order.
- Search by title, artist or album. It ignores case, full-width vs half-width letters, and hiragana vs katakana.
- Keeps playing with the screen off or in another app, with controls in the notification and on the lock screen.
- Earphone buttons work, wired or Bluetooth: one press plays or pauses, two skip to the next song, three go back. Tap the headphones icon to change what two and three presses do, or to turn any of them off.
- Pauses when the earphones are unplugged or disconnected, and for calls.
- Skips a file it can't play.
- Shows English, Chinese, Japanese or Korean, following the phone's language. On Android 13 and later you can also pick it in Settings > Apps > MP3 Player > Language.

Plays MP3, M4A/AAC, OGG/Opus and WAV files, and FLAC on Android 8.1 and later.

## Build

JDK 17 or later and the Android SDK (platform 36):

```
./gradlew assembleRelease
```

The APK is `app/build/outputs/apk/release/app-release.apk`, signed with the debug key unless `MP3PLAYER_KEYSTORE`, `MP3PLAYER_KEYSTORE_PASSWORD`, `MP3PLAYER_KEY_ALIAS` and `MP3PLAYER_KEY_PASSWORD` are set.

Pushing a `v*` tag builds a signed APK and publishes it as a GitHub release.
