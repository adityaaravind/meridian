# Meridian

## Your WHOOP strap, without the subscription.

**Sleep, recovery and strain from the strap you already have, worked out on your Android phone. Free, no account, no cloud.**

Independent project. Not affiliated with WHOOP.

[![Download Meridian 1.0.7 for Android](https://img.shields.io/badge/Download-Meridian_1.0.7_for_Android-e2ff4a?style=for-the-badge&logo=android&logoColor=white&labelColor=16161a)](https://github.com/adityaaravind/meridian/releases/latest/download/meridian-1.0.7.apk)
[![Downloads of the app so far, all versions](https://img.shields.io/github/downloads/adityaaravind/meridian/total?style=for-the-badge&label=Downloads&labelColor=16161a&color=e2ff4a)](https://github.com/adityaaravind/meridian/releases)

**[Download the app](https://github.com/adityaaravind/meridian/releases/latest/download/meridian-1.0.7.apk)** ·
[iPhone test version](#iphone) ·
[Try it with sample data, no strap needed](https://github.com/adityaaravind/meridian/releases/latest/download/meridian-demo-1.0.7.apk) ·
[How to install](#install) · [What is new](MERIDIAN_CHANGELOG.md)

[![The 30-second Meridian film: a 120 day streak of black balls falls apart after one missed day, and in Meridian it stays at 120](docs/assets/meridian/promo.webp)](https://github.com/adityaaravind/meridian/raw/film-miss-a-day/meridian-miss-a-day-30s.mp4)

**[Get the 30-second film with sound](https://github.com/adityaaravind/meridian/raw/film-miss-a-day/meridian-miss-a-day-30s.mp4)** (15 MB). It shows sample data.

- **No subscription.** The app is free and reads the strap over Bluetooth. You do not need a WHOOP login.
- **Private.** Your data stays on your phone. There is no server, no account and no tracking.
- **Kind.** Five good days a week are enough. One missed night a week does not break your streak.

> **Version 1.0.7 is out.** The night now starts when you fall asleep, not when you lie still. Version 1.0.5 ended the buzzing that would not stop on a WHOOP 5.0. If you have an older version, please update. Coming from 1.0 or the beta? See
> [Moving from 1.0](#moving-from-10-or-the-beta). Meridian is a hobby project, tested by one person with one WHOOP 5.0. Read the
> [known limits](#known-limits), and keep a backup.

Meridian pairs with a WHOOP 4.0 or 5.0 strap over Bluetooth and works out sleep, recovery and strain on the phone. It is
a redesign of the Android app of [NOOP](https://github.com/ryanbr/noop). The strap protocol, the scores and the
storage come from that project and its contributors. Meridian adds a new interface and the features below.

The changes in each version are listed in [MERIDIAN_CHANGELOG.md](MERIDIAN_CHANGELOG.md).

## What is in it

- **Now, Night, Move, Mind.** Four pages on the bar. Body and Touch open from Now. Every page can be customised.
- **Bars that say what they show.** Each chart has a number, a name and one line that explains it.
- **Night.** Sleep score, stages, sleep debt and the best time to go to bed.
- **Move.** A strength log, an interval timer and a pace coach that gives a heart rate range for the day.
- **Mind.** 45 guided sessions and 3 sleep stories with AI-made voices, breathing exercises, a journal, and Zen space,
  where you move colour with your fingers.
- **Touch.** A double tap on the strap can be answered with a buzz. Choose what a double tap does and how each reminder buzzes.
- **Records by itself.** Sleep, naps, steps, heartbeats, and walks or runs of ten minutes or more. Other workouts are saved
  when pulse and movement agree, and asked about when it is less clear.
- **Reconnects by itself** after you walk away, after an app update, and while the phone sleeps. The strap keeps
  its data and hands it over when it is back.
- **Notifications.** At most one note a day about what is left to do, and on Sunday your weekly story. Funny or plain.
- **Weekly story.** Your best night, hardest day and calmest day, each ready to share as a picture.
- **Tells you about updates** with a notification and a message when you open the app.
- Nine languages.

## A tour of the app

Every picture shows sample data from the demo version, not a real person.

### Now

The page you open in the morning.

<table>
<tr>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/now.jpg" alt="Now page" width="270"><br><b>Now</b><br>Your Charge in one circle. Slide it to see Rest or Effort. The pointer turns to the value with soft clicks.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/now-plan.jpg" alt="Best bedtime and plan page" width="270"><br><b>Best bedtime and plan</b><br>A bedtime worked out from your own wake-up times and sleep need, then a short list for today that ticks itself off.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/now-beats.jpg" alt="Heartbeats and check-in page" width="270"><br><b>Heartbeats and check-in</b><br>Every beat the strap has counted since your first day, and one question a day about whether a feature works.</td>
</tr>
</table>

### Night

What happened while you slept.

<table>
<tr>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/night.jpg" alt="Night page" width="270"><br><b>Night</b><br>Last night as a clock face: the score, when you fell asleep, how long you slept and when you woke.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/night-stages.jpg" alt="Stages page" width="270"><br><b>Stages</b><br>Awake, REM, light and deep through the night. Stages are estimates.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/night-debt.jpg" alt="Sleep debt page" width="270"><br><b>Sleep debt</b><br>Hours slept each day against the hours you need.</td>
</tr>
</table>

### Move

Training, planned and recorded.

<table>
<tr>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/move.jpg" alt="Move page" width="270"><br><b>Move</b><br>How much Effort fits today's Charge, and four ways to start.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/strength.jpg" alt="Strength page" width="270"><br><b>Strength</b><br>Sets, weight and repeats. Tap "Set done", or tap the strap twice. The rest timer buzzes when it is over.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/intervals.jpg" alt="Interval timer page" width="270"><br><b>Interval timer</b><br>Work, rest and rounds, with a buzz at every change.</td>
</tr>
<tr>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/workout.jpg" alt="Live workout page" width="270"><br><b>Live workout</b><br>Heart rate, zone, Effort and time while you train.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/workouts.jpg" alt="Workouts page" width="270"><br><b>Workouts</b><br>Your week in numbers, and every session. Walks of ten minutes or more are added by themselves.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/workouts-list.jpg" alt="Each sport page" width="270"><br><b>Each sport</b><br>Time, calories and average length for each activity.</td>
</tr>
</table>

### Mind

Quiet things.

<table>
<tr>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/mind.jpg" alt="Mind page" width="270"><br><b>Mind</b><br>Breathing, meditation, stress and journal in one place.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/breathe.jpg" alt="Breathe page" width="270"><br><b>Breathe</b><br>Follow the shape. With a strap you can feel each breath as a buzz.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/meditate.jpg" alt="Meditate page" width="270"><br><b>Meditate</b><br>45 guided sessions and 3 sleep stories, spoken by AI-made voices.</td>
</tr>
<tr>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/zen.jpg" alt="Zen space page" width="270"><br><b>Zen space</b><br>Move colour with your fingers. Nothing to do, nothing to score.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/stress.jpg" alt="Stress page" width="270"><br><b>Stress</b><br>How tense each hour was, compared with your own calm hours of the same day.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/journal.jpg" alt="Journal page" width="270"><br><b>Journal</b><br>Tap what applied yesterday. Later you see what goes with better sleep.</td>
</tr>
</table>

### Body

The readings behind the scores.

<table>
<tr>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/body.jpg" alt="Body page" width="270"><br><b>Body</b><br>HRV, resting heart rate, steps, breathing rate, blood oxygen and weight.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/health.jpg" alt="Health page" width="270"><br><b>Health</b><br>Each reading against its last seven days, and your fitness age.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/vitals.jpg" alt="Vital signs page" width="270"><br><b>Vital signs</b><br>Each value beside your own usual range.</td>
</tr>
<tr>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/trends.jpg" alt="Trends page" width="270"><br><b>Trends</b><br>Rest, Charge and Effort by week, month or year. Bars, never lines.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/hydration.jpg" alt="Water page" width="270"><br><b>Water</b><br>Tap a sip, a cup or a bottle.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/live.jpg" alt="Live heart rate page" width="270"><br><b>Live heart rate</b><br>Your pulse as the strap sends it. This picture was taken without one.</td>
</tr>
</table>

### Touch

Ask the strap without looking at the phone.

<table>
<tr>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/touch.jpg" alt="Ask your strap page" width="270"><br><b>Ask your strap</b><br>Double tap once, twice, three or four times. Each one can be a question, a glass of water or a timer.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/touch-numbers.jpg" alt="How it says a number page" width="270"><br><b>How it says a number</b><br>A long buzz is five, a short one is one.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/touch-patterns.jpg" alt="How it buzzes page" width="270"><br><b>How it buzzes</b><br>Pick a pattern for each reminder and feel it at once.</td>
</tr>
</table>

### Setting up

<table>
<tr>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/setup.jpg" alt="First start page" width="270"><br><b>First start</b><br>Six short pages. You can skip what you do not want to answer.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/empty.jpg" alt="Before your first night page" width="270"><br><b>Before your first night</b><br>Cards without data show a blurred example, marked as one, and say what they need.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/devices.jpg" alt="Devices page" width="270"><br><b>Devices</b><br>Which strap is connected and what it is used for.</td>
</tr>
<tr>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/alarm.jpg" alt="Alarms page" width="270"><br><b>Alarms</b><br>A phone alarm that looks for a light moment, and a buzz on the strap. Keep a backup alarm.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/notifications.jpg" alt="Notifications page" width="270"><br><b>Notifications</b><br>Funny or plain. Each one can be switched off.</td>
<td width="33%" valign="top"><img src="docs/assets/meridian/tour/backup.jpg" alt="Backup page" width="270"><br><b>Backup</b><br>Pick a folder once and it is copied every day.</td>
</tr>
</table>

## Install

You need Android 8.0 or newer.

1. Download [meridian-1.0.7.apk](https://github.com/adityaaravind/meridian/releases/latest/download/meridian-1.0.7.apk) for your
   strap. To look around without a strap, take
   [meridian-demo-1.0.7.apk](https://github.com/adityaaravind/meridian/releases/latest/download/meridian-demo-1.0.7.apk). All versions
   are under [Releases](https://github.com/adityaaravind/meridian/releases).
2. Open the file. Android asks you to allow installs from your browser or file manager.
3. Close the official WHOOP app, then follow the setup.

Meridian installs next to NOOP and does not replace it. Only one app can hold the strap at a time, so force stop the
other one.

### "App not installed"

Meridian 1.0 and 1.0-beta used the same internal name as NOOP, with a different signature. Android refuses that, so they
could not be installed on a phone that has NOOP. Take the newest version: since 1.0.1 it has a name of its own. You do not need to remove NOOP.

### Moving from 1.0 or the beta

Android treats 1.0.1 and later as a new app, so it does not update the old one and starts empty. (From 1.0.1, just install
the new version over it: your data stays.) Your data moves with a backup:

1. In the old app, open Settings, Backup & restore, and tap **Export**. Then force stop the old app in Android's
   settings, so that it does not take new readings from the strap.
2. Install the newest version and open it. In the setup, tap **Restore from a backup** and choose the file. Setup already
   done? Then use **Import** in Settings, Backup & restore.
3. Check that your nights and workouts are there.
4. Choose your backup folder again. The daily backup needs it.
5. Only now uninstall the old app. That deletes its data.

A backup holds your data, your profile and your units. Set alarms, notifications, touch patterns and the order of your
pages again. If you have both apps on the phone, they have the same name and icon. Android's app info shows the version.

### iPhone

There is a first **test version**: [meridian-iphone-1.0.7.ipa](https://github.com/adityaaravind/meridian/releases/download/v1.0.7/meridian-iphone-1.0.7.ipa).
**It has run in Apple's simulator with sample data only. Nobody has used it on a real iPhone or with a strap yet.** Expect faults, and
please report them in [issue 53](https://github.com/adityaaravind/meridian/issues/53).

It is not in the App Store. You need an iPhone with iOS 17 or newer and a computer:

1. Install [Sideloadly](https://sideloadly.io) on a Mac or a Windows PC and connect the iPhone by cable.
2. Drag the `.ipa` file into Sideloadly, sign in with your own Apple ID and press Start.
3. On the iPhone, open Settings, General, VPN & Device Management, tap your Apple ID and then Trust. If iOS asks, turn on
   Developer Mode in Settings, Privacy & Security.
4. Close the WHOOP app before you connect the strap. A strap talks to one app at a time.

With a free Apple ID, the app stops opening after 7 days. Install the same file again and your data stays.

It has Night, Now, Move, Mind and the weekly story. The Touch page, meditation, Zen space and the sounds are on Android only.
The code is on the [`iphone` branch](https://github.com/adityaaravind/meridian/tree/iphone).

## Known limits

- Tested on a real strap: the double tap, its buzz answers, the wake alarm, the HRV reading, and reconnecting after an
  app update and after 26 minutes out of range, without losing a second of data. Not tested on a strap yet: reconnecting
  after a phone restart and water reminders.
- **Newer strap firmware:** people report that some straps stop handing out their stored history a few weeks after the last
  contact with the official app, unless there is a membership. The live heart rate keeps working. We have not seen this
  ourselves ([issue 52](https://github.com/adityaaravind/meridian/issues/52)). If your strap works today, think twice before you update it.
- A WHOOP 5.0 sends single heartbeats only while your wrist is still. An HRV reading takes one to three minutes at rest,
  and live HRV is empty while you move.
- On a WHOOP 5.0 the phone sends the wake buzz, so it must be near you. Keep a normal alarm for anything you cannot miss.
- Recording walks by itself is new. Its rule was checked against one day of raw steps, a day without a walk of ten minutes.
- The interval timer runs only while its page is open.
- Some small labels are still in English when another language is chosen.
- Sleep stages, the time you woke up and breathing rate are estimates. Charge, vitality and body age need four nights of data.
- On a WHOOP 4.0, a night can start while you are still lying awake. A WHOOP 5.0 or MG sends its own sleep signal, a 4.0 does not.
- Sleep time, night HRV, resting pulse, heartbeats, steps and skin temperature were checked against the raw data of one
  strap on 24 December 2026.
- Tested by one person, with one WHOOP 5.0, on one phone and on an emulator. The parts for WHOOP 4.0 and MG come from
  NOOP and have not been checked with Meridian.
- The iPhone version is a first test version. It has not been tried on a real iPhone or with a strap.
- The macOS and iOS code on the `main` branch is NOOP's. Meridian for iPhone is on the `iphone` branch.
- The optional AI Coach is off. If you add your own key, it sends a summary to the provider you choose.

## Privacy

There is no server of ours, no account and no telemetry. Your data leaves the phone only if you export it or switch on
an optional feature that sends it, such as the AI Coach. The app makes two small requests to GitHub: a check for a
newer version, and the daily notification lines. They carry nothing about you. You can turn the update check off in
Settings. More in [Privacy and security](docs/PRIVACY_SECURITY.md).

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
