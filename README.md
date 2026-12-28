# Kick-off Glance

A football-themed Android app that lets a young child (about 6) check their own blood sugar. It reads the same
Nocturne (Nightscout-compatible) share link as [CGM Glance](https://github.com/Lanthanum89/cgm-glance) and shows it
as one picture and one short sentence.

It is a display only, not a medical device, and never a basis for treatment decisions. The CGM's own app, the
phone it is paired with and the grown-ups' own app stay the real alarm.

**Status: scope only. Nothing is built yet.**

## What the child sees

One screen, no scrolling, no menus. A pitch, a ball, the number, and one sentence.

| State (same limits as CGM Glance) | Picture | Words (draft, to be agreed) |
|---|---|---|
| In range, 3.9 to 10.0 | Green pitch, ball rolling | "Game on!" |
| High, 10.1 to 13.8 | Pitch stays calm, ball up high | "A bit high. A grown-up will sort it." |
| Very high, 13.9 and over | Ball right up in the air | "Tell a grown-up." |
| Low or low soon, 3.0 to 3.8 or heading under 3.9 | Referee's whistle, play stopped | "Time out. Tell a grown-up." |
| Very low, under 3.0 | Whistle, whole screen changes | "Get a grown-up now." |
| No reading for 15 minutes | Empty pitch | "Can't see the ball. Ask a grown-up." |

- **The ball is the trend arrow:** rolling along the ground when steady, climbing or dropping when the reading is.
- **The number is shown,** in mmol/L, smaller than the picture. A grown-up can hide it.
- **Tap to hear it:** the sentence is read aloud by the phone's own voice, offline, for a child who is still learning to read.
- **Light by day, Dark from sunset,** as in CGM Glance, so it doesn't light up a bedroom.
- **Home screen widget:** the same picture, small.

## Rules for the design

These matter more than the theme.

- **A reading is never a score.** No goals, points, streaks, stars or league tables for being in range. The child
  can't control the number, and shouldn't feel they lost when it is high or low.
- **No yellow or red cards.** In football a card means you did something wrong. Highs and lows are not fouls.
  A stopped game (the whistle, a time out) carries no blame.
- **The only thing the app ever tells the child to do is find a grown-up.** No food, drink, insulin or exercise advice.
- **Fun is kept apart from the numbers:** choosing kit colours and a ball. Nothing unlocks from readings.
- **Short words, one sentence at a time,** and a picture that says the same thing without them.

## What is left out of CGM Glance

Statistics, GMI and HbA1c, time in range, delta, the explorable graph, bolus and carbs, insulin and carbs on
board, sensor and pod life, the recheck timer, mg/dL, the twelve fonts and the colour editor.

## Grown-up corner

Behind a gate a young child won't pass by accident (press and hold, then a sum). It holds:

- the share link
- show or hide the number
- whether highs say anything at all
- nudges: off, or low and low soon only
- kit colours can also be changed from the child's screen

## Privacy

- No name, photo, birthday or school anywhere: not in the app, the code, the commits, the pictures or the docs.
- No real clubs, crests, kits or players. They are trademarks, and a favourite team helps identify a child.
- Pictures in this repo use made-up readings.
- The share link stays on the phone, and the app only contacts the server in that link. No analytics, no accounts.

## How it will be built

- A new app (`io.github.lanthanum89.kickoff`) so it installs beside CGM Glance.
- Copied from CGM Glance with their tests: `Glucose.kt` (the rules), `Feed.kt`, `Background.kt`, and a slimmer
  `Store.kt` and `Widget.kt`. The limits (3.0, 3.9, 13.9, low soon, 15 minutes to "no data") must stay the same as
  CGM Glance, so the child's screen and the grown-up's never disagree. A test will pin them.
- New: one Compose screen that draws the pitch and ball, the grown-up corner, and the spoken sentence.
- Android 12 or later, Kotlin and Compose, no new dependencies.

Order of work:

1. Core copied over, with tests passing.
2. The child's screen with all six states, checked with made-up readings.
3. Grown-up corner and the gate.
4. Widget.
5. Tap to hear, kit colours.
6. Later, if wanted: a bedside screen saver.

## To decide

- The words in the table above.
- Which device the child will use (own tablet, an old phone, a grown-up's phone). This settles whether nudges and
  the widget are worth having.
- Whether highs should say anything to the child, or look the same as in range.
