# Kick-off Glance

A football-themed Android app that lets a young child check their own blood sugar. It reads the same
Nocturne (Nightscout-compatible) share link as [CGM Glance](https://github.com/Lanthanum89/cgm-glance) and shows it
as one picture and one short sentence.

It is a display only, not a medical device, and never a basis for treatment decisions. The CGM's own app, the
phone it is paired with and the grown-ups' own app stay the real alarm.

**Status: first build. It passes its tests, and is being tried on a phone.**

<img src="docs/screens.png" alt="Eight screens. Four show a big number over a line marked low, in range and high: 5.5 game on, 13.1 a bit high, 3.7 time out with a whistle, 2.8 get a grown-up now on a red sky. Then an empty grey pitch with no number, 6.7 game on at night on a dark card, game on in daylight with the number switched off, and 6.7 game on with a second plate that says new pod soon">

The readings in these pictures are made up.

## What the child sees

One screen, no scrolling, no menus. The number, a line that shows where it sits, one sentence, and a pitch with a ball.

| State (same limits as CGM Glance) | Picture | Words (draft, to be agreed) |
|---|---|---|
| In range: 3.9 up to the top of the feed's target range, usually 10.0 | Blue sky, ball rolling | "Game on!" |
| High: above the target range, under 13.9 | Sky stays blue, ball in the air | "A bit high. A grown-up will sort it." |
| Very high, 13.9 and over | Amber sky, ball right up in the air | "Tell a grown-up." |
| Low or low soon, 3.0 to 3.8 or heading under 3.9 | Amber sky, a whistle, ball still | "Time out. Tell a grown-up." |
| Very low, under 3.0 | Red sky, a bigger whistle | "Get a grown-up now." |
| No reading for 15 minutes | Grey sky, empty pitch | "Can't see the ball. Ask a grown-up." |

- **An arrow beside the number** points the way it is going, the same way as the grown-ups' arrow: straight across
  when steady, sloping or straight up and down when it is changing, and doubled when it is changing very fast. The
  widget has the same arrow beside its number.
- **The ball moves the same way:** rolling along the ground when steady, climbing or dropping when the reading is.
- **Below the feed's target but not under 3.9** is "below range" in CGM Glance. Here it is still "Game on!", because
  there is nothing for the child to do about it.
- **The number comes first,** big, in mmol/L, so the child learns their levels. Under it a line marks where it sits:
  low, in range or high, with 3.9 and the top of the target range written where the parts meet. A grown-up can hide both.
- **Sensor and pod changes:** a second plate says "New pod soon." in a pod's last 12 hours and "New sensor soon." in a
  sensor's last day, then "Time for a new pod. Tell a grown-up." once it has run out. Read from the changes logged in
  the feed, for a Dexcom G7 and an Omnipod, with CGM Glance's figures. Nothing shows if the feed has no change logged.
- **Tap to hear it:** the sentence is read aloud by the phone's own voice, offline, for a child who is still learning to read.
- **Light by day, Dark from sunset,** as in CGM Glance, so it doesn't light up a bedroom.
- **Home screen widget:** the same picture, small, with the sentence beside it.

## Rules for the design

These matter more than the theme.

- **The number is there to be understood, not judged.** The line says where it sits and nothing more. No part of it
  is called good or bad, and nothing is counted, kept or compared with yesterday.
- **A reading is never a score.** No goals, points, streaks, stars or league tables for being in range. The child
  can't control the number, and shouldn't feel they lost when it is high or low.
- **No yellow or red cards.** In football a card means you did something wrong. Highs and lows are not fouls.
  A stopped game (the whistle, a time out) carries no blame.
- **The only thing the app ever tells the child to do is find a grown-up.** No food, drink, insulin or exercise advice.
- **Fun is kept apart from the numbers:** choosing kit colours and a ball. Nothing unlocks from readings.
- **Short words, one sentence at a time,** and a picture that says the same thing without them.

## What is left out of CGM Glance

Statistics, GMI and HbA1c, time in range, delta, the explorable graph, bolus and carbs, insulin and carbs on
board, the sensor and pod countdown bars and pod nudges, the recheck timer, mg/dL, the twelve fonts and the colour editor.

## Grown-up corner

Behind a gate a young child won't pass by accident (press and hold, then a sum). It holds:

- the share link
- show or hide the number
- whether a high says anything (very high always does)
- whether sensor and pod changes show on the child's screen, and how long each has left
- the nudge for a low or a low on its way, on or off
- what the reading is right now in plain figures, and any problem reaching the feed

It shuts itself whenever the app leaves the screen. The kit and the ball are chosen on the child's screen.

## Privacy

- No name, photo, birthday or school anywhere: not in the app, the code, the commits, the pictures or the docs.
- No real clubs, crests, kits or players. They are trademarks, and a favourite team helps identify a child.
- Pictures in this repo use made-up readings.
- The share link stays on the phone, and the app only contacts the server in that link. No analytics, no accounts.

## How it works

- `Glucose.kt`: the rules, copied from CGM Glance and cut down, plus which picture each reading gets. Unit tested,
  with one test that pins the limits (3.0, 3.9, 13.9, low soon, 15 minutes to "can't see the ball") to CGM Glance's.
- `Feed.kt`, `Store.kt`, `Background.kt`: reading the share link, what the phone remembers, and fetching in the background. Also from CGM Glance.
- `Scene.kt`: draws the pitch, ball, whistle and kit. The screen, the widget and the tests share it.
- `KidScreen.kt`, `GrownUps.kt`, `MainActivity.kt`: the child's screen, the grown-up corner and its gate, and reading aloud.
- `Widget.kt`: the home screen widget.

## Install

Needs Android 12 or later and your own Nocturne share link.

1. Add this repo's address to [Obtainium](https://github.com/ImranR98/Obtainium), or download `kickoff.apk` from Releases.
2. Open the app (it's called Kick-off), paste the share link and allow notifications.
3. In the grown-up corner, tap **Allow updates**, so the phone doesn't stop it while it sleeps.
4. Add the Kick-off widget to the home screen.

To get back to the grown-up corner later, press and hold **Grown-ups** for two seconds, then answer the sum.

## Build

Pushing to `main` tests, lints, signs and publishes `kickoff.apk` as a release, unless only the README, licence or
`docs` changed. A pull request is tested and linted too, but not signed or published.

To build on your own computer, install Gradle 8.14.3 and JDK 17, then run `gradle testDebugUnitTest assembleDebug`.
The tests also draw every state and save the pictures to `app/build/shots`, so the screens can be looked at without
a phone.

Signing uses the `KEYSTORE_BASE64` and `KEYSTORE_PASSWORD` secrets. Updates only install over the top when they are
signed with the same key, so keep a backup of it.

## Not built yet

- A bedside screen saver.

## To decide

- The words in the table above.
- Which device the child will use (own tablet, an old phone, a grown-up's phone). This settles whether nudges and
  the widget are worth having.
- Whether highs should say anything to the child, or look the same as in range.

## Credits

The logo and launcher icons were designed by
[mohaaraa099](https://github.com/mohaaraa099).
