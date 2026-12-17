# Talk to Claude

An unofficial Android Auto tile for the Claude app. Tap it in your car and Claude's voice mode starts on your phone, on
your own Claude subscription. No root, no API key, no internet permission.

- Start a new chat or keep talking in the last one.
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

Keep the phone unlocked while you drive. Android's **Extend Unlock** can do that with your car's Bluetooth.

## Privacy

The helper uses Android's accessibility access to press buttons in Claude. That access is powerful, so the app looks
only at Claude, stores nothing and can't go online.

## Build

- Ubuntu 24.04: install the packages listed in `build.sh`, then run `./build.sh`
- Mac with Android Studio: `./build-mac.sh --install` (not tried yet)
- Tests: `./test.sh`, against a simulated phone

Not affiliated with or endorsed by Anthropic or Google. [MIT](LICENSE).
