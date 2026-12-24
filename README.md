# Meridian

**A calm Android app for your WHOOP strap. No account, no cloud. Your data stays on your phone.**

![Meridian on Android](docs/assets/meridian/store-panels.jpg)

> **Beta 1.0.** This is a hobby project and an early test version. Expect faults, and keep a backup.

Meridian pairs with a WHOOP 4.0 or 5.0 strap over Bluetooth and works out sleep, recovery and strain on the phone. It is
a redesign of the Android app of [NOOP](https://github.com/ryanbr/noop). The strap protocol, the scores and the
storage come from that project and its contributors. Meridian adds a new interface and the features below.

## What is in it

- **Now, Night, Move, Mind.** Four pages on the bar. Body and Touch open from Now. Every page can be customised.
- **Bars that say what they show.** Each chart has a number, a name and one line that explains it.
- **Night.** Sleep score, stages, sleep debt and the best time to go to bed.
- **Mind.** 45 guided sessions and 3 sleep stories with AI-made voices, breathing exercises, and Zen space, where
  you move colour with your fingers.
- **Touch.** Choose what a double tap on the strap does and how each reminder buzzes.
- Nine languages.

| Body | Move |
|---|---|
| ![Body](docs/assets/meridian/body-hrv.jpg) | ![Move](docs/assets/meridian/move-workouts.jpg) |
| **Breathe and Stress** | **Meditate** |
| ![Breathe and Stress](docs/assets/meridian/breathe-stress.jpg) | ![Meditate](docs/assets/meridian/meditate.jpg) |

The pictures show sample data.

## Install

You need Android 8.0 or newer.

1. Download the app from [Releases](https://github.com/adityaaravind/meridian/releases). Take `meridian-1.0-beta.apk` for your strap, or
   `meridian-demo-1.0-beta.apk` to look around with sample data and no strap.
2. Open the file. Android asks you to allow installs from your browser or file manager.
3. Close the official WHOOP app, then follow the setup.

Meridian installs next to NOOP and does not replace it.

## Known limits of this beta

- These parts of Touch have not been confirmed on a real strap yet: the double tap actions, the buzz patterns, water
  reminders, and skipping the strap's own alarm. Do not rely on them to wake you.
- Tested by one person, on one phone and on an emulator.
- Only the Android app is Meridian. The macOS and iOS code in this repository is NOOP's, unchanged.
- The optional AI Coach is off. If you add your own key, it sends a summary to the provider you choose.

## Privacy

There is no server, account or tracking. By default the app makes one request of its own: once a day it asks GitHub if
a newer version exists. You can turn that off in Settings. More in [Privacy and security](docs/PRIVACY_SECURITY.md).

## Build

```bash
cd android
./gradlew assembleFullDebug
```

You need JDK 17 and the Android SDK. `assembleDemoDebug` builds the version with sample data.

## Credit and licence

- Built on [NOOP](https://github.com/ryanbr/noop), starting from commit
  [`2a1de760`](https://github.com/ryanbr/noop/commit/2a1de7609843b095505274ad6fc811757210be80). Its full history and
  [contributors](https://github.com/ryanbr/noop/graphs/contributors) are there.
- Licence: [PolyForm Noncommercial 1.0.0](LICENSE), the same as NOOP. You may use, change and share it for
  non-commercial purposes.
- Fonts, voices, shaders and protocol research: [ATTRIBUTION.md](ATTRIBUTION.md) and [NOTICE](NOTICE).

Meridian is independent. It is **not affiliated with, endorsed by or connected to WHOOP, Inc.** It is **not a medical
device** and gives no medical advice. See [DISCLAIMER.md](DISCLAIMER.md).

Problems with Meridian belong in [this repository's issues](https://github.com/adityaaravind/meridian/issues), not with NOOP.
