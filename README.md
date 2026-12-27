# Talk to Claude

An unofficial Android Auto tile for the Claude app. Tap it in your car and Claude's voice mode starts on your phone, on
your own Claude subscription. No root, no API key, no internet permission.

- Start a new chat or keep talking in the last one.
- Pin your Claude projects. Each gets its own tile, which starts voice mode in that project: in its main chat if the
  project has threads, otherwise in a new chat.
- Presses "Tap to resume" for you when something interrupts Claude.
- Put music on and Claude closes. Pause stops Claude and brings your music back.

> Early and lightly tested: one Pixel 11, one car. A Claude or Android Auto update can break it. Set it up and try it
> while parked.

## Install

You need Android 10 or later, the Claude app and Android Auto.

1. Install the APK from Releases, or build it yourself.
2. Open **Talk to Claude** and turn on the helper. If the switch is greyed out: App info > three dots > **Allow
   restricted settings**.
3. In Android Auto's settings, tap **Version**, then **Version and permission info** 10 times. Then three dots >
   **Developer settings** > **Unknown sources**.
4. Reconnect to the car. The tile is with your other apps.

To pin a project, open it on claude.ai in a browser and copy the page's address. In **Talk to Claude**, under **Pinned
projects**, enter that address and the project's name exactly as Claude shows it. Press **Try it** while parked.

Keep the phone unlocked while you drive. Android's **Extend Unlock** can do that with your car's Bluetooth.

## Privacy

The helper uses Android's accessibility access to press buttons in Claude. That access is powerful, so the app looks
only at Claude, stores nothing it reads and can't go online. The names and links of projects you pin stay on the phone.

## Build

You need Android Studio, or JDK 17 or later and the Android SDK with `ANDROID_HOME` set. Open the folder in Android
Studio, or:

- Install on the phone that's plugged in: `./gradlew installDebug`
- Build the release APK: `./gradlew assembleRelease`, which puts it in `app/build/outputs/apk/release`
- Unit tests and lint: `./gradlew build`. The tests run whole conversations against a simulated phone. That proves the
  logic, not that Claude and the car behave the same way, so try changes on a real phone too.
- Tests on an emulator: `./gradlew connectedDebugAndroidTest`. Unplug your own phone first: this uninstalls the app when
  it's done, and the helper's permission goes with it.

The decisions are in `core/`, which uses nothing from Android. Everything else connects it to the phone and the car.

Builds are signed with `signing.p12` in this folder if there is one. Keep a backup: Android only installs an update
signed with the same key. `SIGNING_PASSWORD` sets its password.

### Release

Raise the number in `VERSION` and push to `main`. GitHub then builds, tests and signs the app and publishes the APK under
Releases. It needs the signing key once, as a repository secret:

    base64 -i signing.p12 | gh secret set SIGNING_KEY

If you set a custom `SIGNING_PASSWORD` for local builds, run `gh secret set SIGNING_PASSWORD` and enter the same
value at the prompt. Otherwise leave this secret unset.

### Try it without a car

Install **Android Auto Desktop Head Unit Emulator** from Android Studio's SDK Manager. In Android Auto's settings on the
phone, tap three dots > **Start head unit server**, then run:

    adb forward tcp:5277 tcp:5277
    $ANDROID_HOME/extras/google/auto/desktop-head-unit

The app's log: `adb logcat -s TalkToClaude`

Not affiliated with or endorsed by Anthropic or Google. [MIT](LICENSE).
