# Meridian changelog

## 1.0.7 (December 2026)

Installs over 1.0.1 to 1.0.6, and your data stays.

**Fixed**
- A night could start while you were still lying awake, because a still wrist looks the same either way. That made "Slept" too
  long and Rest too high, and it shifted Charge. On a WHOOP 5.0 or MG, the strap's own sleep signal now sets the start.
- A quiet evening could be stored as a night of its own. When the strap says you were awake, it no longer counts, and one that
  is already stored is removed. Nights you edited are left alone. The nap question is no longer asked for such an evening.
- An app update now calculates the last three weeks again once. Until now, old numbers stayed until new strap data came in.
- The time below the circle on Now is the bedtime for tonight. It now says "Bed tonight".

**Limits**
- A WHOOP 4.0 does not send this sleep signal, so its nights are found as before.
- The time you woke up is still an estimate.

## 1.0.6 (December 2026)

Installs over 1.0.1 to 1.0.5, and your data stays.

**Fixed**
- On Android 8 to 13, the import from Health Connect failed with an error, and the app could close on the Now page once your
  Health Connect steps were shared. The coach answered without your workouts, and did not say so. Every version up to 1.0.5
  had this: three places used a date function that only exists since Android 14. The release build now refuses such calls.
- During a workout, the word "Effort" broke in the middle on a narrow phone. The four figures now stand two by two.

**New**
- When the strap is connected but hands out no stored history, the Now page says so and offers to ask again. Without that
  history there is no sleep and there are few daily numbers, and until now nothing explained why.

## 1.0.5 (December 2026)

Installs over 1.0.1 to 1.0.4, and your data stays.

**Fixed**
- On a WHOOP 5.0, one single buzz could go on without end. When Meridian had nothing to tell yet, for example after "How
  charged am I" without a score, it asked for eight loops, and the motor chip in the strap reads that value as "loop
  forever". 1.0.3 and 1.0.4 looked for the cause elsewhere. Measured on a WHOOP 5.0: 138 seconds before, until it was
  stopped by hand, and 3.9 seconds now.
- "Stop buzzing" did not reach a WHOOP 5.0. Now it does, and the strap confirms it.
- Live beats are drawn only while they fit your pulse. A moving wrist used to add noise.
- Full stops and colons in the dotted font are clean dots.

**New**
- "Let the strap buzz" in Touch: one switch for every buzz except the wake alarm.
- After three answers in two minutes, or after "Stop buzzing", the strap leaves double taps unanswered until ten minutes
  pass without one. "Listen again now" ends that early.

## 1.0.4 (December 2026)

Installs over 1.0.1, 1.0.2 and 1.0.3, and your data stays.

**New**
- "Goals of the week" on the Now page: seven hours of sleep, your steps and five minutes of calm. Five good days are
  enough, and it says how last week went.
- The streak counts nights with measured sleep, and one missed night a week no longer ends it.

**Better**
- Settings are in five groups: You, Health, Strap and scores, Look, Data and app. All switches look the same, and their
  descriptions are short.
- Settings of NOOP's old look are gone: theme presets, chart colours, accent colour, gauge styles, and switches for
  transparent cards, the sky behind cards and the bar over the page. "Buzz the time" is gone from Settings; the hourly
  buzz is still in Touch.

**Fixed**
- After a night without the strap, the steps, Effort, calories and workouts of the next day were added to the day before,
  and the next day was empty. With several such nights in a row, all of those days ran into one. Each day now has its own.
- More ways in which a strap could be made to buzz without end: every buzz now has a hard limit, at most five double taps
  a minute are answered, buzzes that come late are dropped, and "Stop buzzing" also ends a wake alarm.
- AI Coach: choosing "Custom" as the provider closed the app.
- The sleep on the dial could be missing for a few minutes after the night was scored.
- The morning note makes no joke when Charge is low.

## 1.0.3 (December 2026)

Installs over 1.0.1 and 1.0.2, and your data stays.

**Better**
- Labels that were still in English are translated into all nine languages. French says "tu" everywhere.
- "What's new" starts with the newest version.
- The row about a new version in Updates opens its page.

**Fixed**
- Choosing a backup in "Import WHOOP export" read the whole file as one table, ran out of memory and closed the app. The
  same picker now recognises a backup. First start restores it, Data sources says where to restore it.
- WHOOP 4.0: scoring read the whole heartbeat history again for every day it looked at. It now stops at once.
- A strap could buzz without end: it felt its own buzz, reported it as a double tap, and that started the next answer.
  Double taps now count only when the strap has been quiet for two seconds, and not while it is put on or taken off.
  Touch has a "Stop buzzing" button.
- Labels that were cut off in German, French, Spanish and Russian.
- Without internet, the check for a new version was skipped for a day. It now tries again after an hour.
- The numbers on "How your scores work" were in another font.

## 1.0.2 (December 2026)

Installs over 1.0.1, and your data stays.

**New**
- When a new Meridian is out, you get a notification, and a message when you open the app. "Update" opens the release page.
  "Not now" is good for three days. The app asks GitHub once a day, also when it is closed. "Check automatically" in
  Settings switches all of it off.
- The day's note comes at midday on weekends. On Sunday it is your weekly story, and a tap opens it.
- The weekly story card in Trends shows the first story, its day and its number.

**Fixed**
- Sharing the weekly story did nothing. The button is now on the story itself and makes a picture of the card you see. The
  screenshot in a bug report had the same fault.
- Notifications showed NOOP's heart. They now carry the Meridian mark.
- The day's note could replace a battery warning, because both used the same number.

## 1.0.1 (December 2026)

**Fixed**
- "App not installed" on a phone that has NOOP. Meridian 1.0 used the same Android app id as NOOP's own release,
  `com.noop.whoop.staging`, but was signed with another key, and Android refuses that. Meridian's id is now
  `io.github.adityaaravind.meridian`, so both can be installed.
- Some texts on the Breathe, Live workout, Workouts and Water pages were always in English.

**Moving from 1.0 or 1.0-beta**

To Android, 1.0.1 is a new app. It does not update the old one, and it starts empty.

1. In the old app, open Settings, Backup & restore, and export a backup. Then force stop the old app, so that it does not
   take new readings from the strap.
2. In 1.0.1, open Settings, Backup & restore, and import the file.
3. Check your data.
4. Choose your backup folder again.
5. Only then uninstall the old app. That deletes its data.

A backup holds your data, profile and units. Alarms, notifications, touch patterns and the order of your pages have to be
set again.

## 1.0 (25 December 2026)

The first stable release.

**New**
- Strength log with 29 exercises, sets with weight and repeats, and a rest timer that buzzes.
- Interval timer, pace coach (a heart rate range for the day, with a buzz when you leave it), and a journal with
  questions for the last seven days.
- Touch patterns on the strap: a double tap is answered with a buzz.
- A daily check-in question.
- Notifications with short lines that can be refreshed once a day.
- A heartbeat counter on the Now page: all beats since your first day, and those of today.
- Walks and runs of ten minutes or more are saved by themselves after a sync, from the strap's own step labels. Other
  workouts are saved when the pulse is well into exercise and the wrist moves, and asked about when it is less clear.
  Naps are saved when the strap itself says you were asleep. All of it can be renamed, removed or switched off.
- Choosing a backup folder switches on a daily backup. Today's plan asks for a folder after two nights.
- Slide the circle on Now to move between Rest, Charge and Effort. The pointer on every dial and on the sleep clock turns
  to its value with soft clicks. It is silent when the phone is on silent.

**Changed**
- Reconnecting to the strap is more persistent. The app tries again after half a second, does not stop after short
  links, is woken by a system alarm while the phone sleeps, and starts again after a phone restart or an app update.
  Reconnecting after an update and after leaving the range was tested on a strap. Radio range cannot be fixed; the strap stores its data and hands it over later.
- One card standard across all pages.
- The bar at the bottom shows in the rooms only, so it no longer covers a button on other pages.
- Setup shows preset age, weight and height in grey and leaves them unset until you touch them.
- Cards without data show a blurred example and say what they need.
- The update notes and the updates card are Meridian's own. NOOP's release history no longer appears in the app.

**Fixed**
- Stress counted sleeping hours as waking hours.
- The stress card opened to an empty page.
- Live HRV could be shown from too few beats. It now needs at least 20 clean beats.
- Calories were labelled "Active energy", but they include resting calories. The label is fixed.
- Vitality and body age were shown after a single night. They now need four nights.
- Some words for Effort and Charge were wrong in several languages.
- Buzz answers could miss a buzz, which made a wrong number. A WHOOP 5.0 drops a buzz that is sent while the one before
  it still runs. Each pause now follows from the length of the buzz before it.
- After a refused Bluetooth permission nothing said what was missing. The app now names it and opens Android's settings.
- For a moment after opening, the app said there were no nights and no scores while it was still reading them.
- Devices showed a strap as seen a few minutes ago when none had ever connected.
- Example cards could not be read in the light theme.
- Weight shows nothing until you enter it. Before, the preset of 75 kg looked like your own. Today's plan asks for weight and sex, because calories use presets until then.
- "In bed" on the sleep page now covers the whole night, also when it was split in two.
- The sleep debt text says what the number is: about half of the sleep you missed, carried over.
- The HRV reading on the Heart rate page nearly always ended without a number on a WHOOP 5.0, because that strap sends
  heartbeats in bursts and the reading allowed one minute for them. It now goes on for up to three minutes until there
  are enough, takes no difference across a pause, and says so when too few arrived.
- Live HRV, the time between beats and the live pulse stayed on the page after the strap had stopped sending them. Beats
  now go after 5 seconds and the pulse after 15.
- The Heart rate page showed a dash for the pulse after opening, although the strap was sending one.
- Seconds with a steady pulse were missing from the average of a workout.
- A double tap that asks for the pulse no longer answers with an old one when the strap is off the wrist.
- A week in the metric explorer took the last seven readings instead of the last seven days.
- The lab book deleted a reading without a question. The app now asks first.
- New cards no longer appear above the circle when you had rearranged a page.
- Long button labels shrink and are no longer cut off.
- Taking the strap off in the afternoon changed last night's sleep total and added a "may be incomplete" note. The total
  now stays the same.
- The moving colours kept the phone's tilt sensor running after the app was closed, which used battery.
- Workouts were deleted without a question. The app now asks first.
- "Back to an easy pulse" buzzed again and again when the pulse sat at the edge of a zone. It now buzzes once, after real
  effort.
- VO2 max stood next to the fitness age although it can come from another formula, and the two could contradict each other.
  It is now shown there only when both use the same one, which needs your waist size.
- A WHOOP 5.0 never got the wake buzz, because its own alarm does not take NOOP's command. The phone now sends the buzz
  itself, keeps trying while the strap is out of reach, and rings when it cannot get through.
- Rest showed one number in the morning note and the widget, and another on Now. There is one number now.
- Editing a nap rewrote the night of that day. A nap is now edited alone.
- A nap added on a day with an imported night could hide the night, or was not shown. Both are shown now.
- A nap added in the middle of a recorded night was saved and never shown. The app now says why it cannot be added.
- "Move anyway" in the sleep editor did nothing. It now moves the sleep, and what is left out can be restored.
- The night picker opened the night before the date you tapped. The date you tap is now the date the night is named after.
- The time pickers for sleep and naps ignored the 12 or 24-hour setting.
- A workout that got no pulse was dropped although "End" said it would be saved. Its time is now kept, and the pulse is
  filled in from the strap's memory when there is any. A workout can also be started without a link to the strap.
- A strength session was lost when Android closed the app. It now goes on. Rest time and interval settings are remembered.
- Merging workouts asks first and refuses workouts that lie more than an hour apart.
- Naps and workouts are looked for after the night is scored, not in the middle of a sync, so an evening on the couch is
  no longer taken for a nap.
- Breathing, meditation and interval sessions stop for a phone call, keep the screen on and survive a turned phone.
- The circle on Now was cut off while it slid.
- Nights were missing for people who wear the strap only at night: two of them were joined into one very long block and dropped.
- Water is shown in fluid ounces when the units are imperial.
- Importing a backup on the Settings page replaced everything without a question. It now asks first.
- Breathe keeps the length of the last session.
- The steps line in today's plan opened an empty page. It opens the steps page now.
- Two alarm times such as 10:00 AM and 10:40 AM fit side by side.
- Trends keeps the chosen range after the weekly story.
- Tapping a row in a picker wheel, such as the language, now selects it.
- Several cards cut off words in German or with Android's larger text sizes, and one row of buttons lost its last button.

Numbers were checked against the raw data from one strap. Sleep stages and breathing rate are estimates.

## 1.0-beta (24 December 2026)

The first public version.

- Four pages: Now, Night, Move and Mind, with Body and Touch opened from Now.
- Bars instead of line graphs, each with a number, a name and a short explanation.
- Zen space, 45 guided sessions and 3 sleep stories.
- Water reminders and skipping the next strap alarm.
- Its own update check.
