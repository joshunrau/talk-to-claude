# Notes for working on this

An Android Auto media tile opens the Claude app's voice mode, presses "Tap to resume", and hands the audio back to music.
`core/` holds the decisions, `Talk.java` runs a conversation, `HelperService.java` reads and presses Claude's controls,
`CarTileService.java` is the tile. It has to be a media app: on a real car, Android Auto shows no other kind of
sideloaded tile.

## Testing
`./test.sh` runs the control code against a hand-written simulator. It proves the logic against our assumptions and
nothing more: several versions passed it and then failed in a real car. Test on a phone before saying something works.

- Logs: `adb logcat -s TalkToClaude`, or **Share report** in the app.
- A car on your desk: install "Android Auto Desktop Head Unit Emulator" from Android Studio's SDK Manager. On the phone,
  Android Auto settings > three dots > Start head unit server. Then `adb forward tcp:5277 tcp:5277` and run
  `desktop-head-unit` from `extras/google/auto` in the SDK.
- Who holds the audio: `adb shell dumpsys audio` and `adb shell dumpsys media_session`.
- `tools/check_api.py <current.txt> out/classes.dex` checks every Android call against AOSP's `core/api/current.txt`.

## Seen on a real phone (Android 17, Android Auto 18.1)
- Claude's voice mode holds a playback stream with usage 2 (voice communication) open while it runs.
- Android's accessibility cache showed controls that had been gone for 2 to 4 s, so `forgetOldScreen()` empties it
  before every look.
- Music started while voice mode is open is cut off after 300 to 500 ms. Suspect: Claude taking audio focus back.
- Android Auto seems to send one "play" by itself about 1.6 s after connecting.

## Rules
No internet permission. Look only at `com.anthropic.claude`. Never tap by position when a press is refused. No chat text
in logs. Nothing that needs the driver to look at the phone.
