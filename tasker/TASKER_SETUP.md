# Quick route: import the ready-made project

1. Download `ClaudeAuto.prj.xml` from the latest GitHub release.
2. Tasker > long-press the home icon (project tabs, bottom-left) > Import Project > pick the file.
3. Open the Claude Auto project > Tasks > CA Setup and tap play. Type the number in the box that pops up (your own while testing) and tap OK.
4. Make sure the 4 profiles are switched on, and tap the checkmark to save.
5. Grant Tasker: SMS, Location (allow all the time), Battery Unrestricted, Appear on top.

The manual steps below build the same thing by hand.

# Tasker hooks for Claude Auto: Family v1

The Action Deck app never sends texts or plays audio itself. Every tap sends a broadcast,
and Tasker does the work. Set this up once, parked, before testing in the car.

## 0. One-time setup

1. Install **Tasker** from Google Play.
2. Grant Tasker these permissions when asked (or in Settings > Apps > Tasker > Permissions):
   SMS, Location (Allow all the time), Notifications.
3. Settings > Apps > Tasker > **Appear on top**: allow. This lets Tasker open your music app from
   the background (Android blocks background app launches otherwise).
4. Settings > Apps > Tasker > Battery: **Unrestricted**. Android 17 and One UI kill background
   receivers on "Optimized"; Tasker's Intent Received profiles must stay alive.
5. In Tasker: Vars tab > add a global variable **%BRONWYN** = Bronwyn's mobile number
   (digits only, e.g. 5015550123).

Extras from the app arrive as local variables: extra `text` becomes `%text`, extra `state` becomes
`%state`. If a variable shows up empty while testing, add a temporary *Alert > Flash* action with
`%text` to see what Tasker received.

## 1. Profiles (one per action)

Create each profile as: Profiles tab > + > **Event > System > Intent Received**, set **Action** to the
value below, leave everything else blank, then link it to the task named next to it.

| Profile name | Intent action | Linked task |
| --- | --- | --- |
| CA Arrived | `claudeauto.ARRIVED` | CA Arrived |
| CA Message | `claudeauto.MESSAGE` | CA Message |
| CA Heading Home | `claudeauto.HEADING_HOME` | CA Heading Home |
| CA On My Way | `claudeauto.ON_MY_WAY` | CA On My Way |

## 2. Tasks

### CA Arrived
1. Location > **Get Location v2** (Timeout: 30)
2. Variables > **Parse/Format DateTime** (Input Type: Now, Output Format: `h:mm a`)
3. Phone > **Send SMS** (Number: `%BRONWYN`,
   Message: `I'm here (%formatted). https://maps.google.com/?q=%gl_coordinates`)
4. Alert > **Say** (Text: `Bronwyn notified.`, Stream: Navigation)

### CA Message
1. Task > **If** `%text ~ On my way/Running a few minutes late/Got them — heading home`
   (only the three presets get texted; any other app sending this broadcast is refused)
2. Phone > **Send SMS** (Number: `%BRONWYN`, Message: `%text`)
3. Alert > **Flash** `Claude Auto: message sent`
4. Task > **Else**, Alert > **Flash** `Claude Auto: blocked a message that is not one of the presets`
5. Task > **End If**

### CA Heading Home
1. Phone > **Send SMS** (Number: `%BRONWYN`, Message: `Heading home`)
2. Alert > **Say** (Text: `Sent heading home.`, Stream: Navigation)

### CA On My Way (v2)
1. Task > **If** `%text ~ On my way/Heading to the dock` (anything else is refused)
2. Task > **If** `%to ~ bronwyn` > Send SMS to `%BRONWYN`, **Else** Send SMS to `%number`, **End If** (message `%text`)
3. Alert > **Flash** `Claude Auto: on my way sent`, **Else** Flash "blocked", **End If**

## 3. Earlier Family profiles (keep them)

The spoken pickup cue (calendar event "Pickup Prep" + car Bluetooth or library location) from the
roadmap doc still runs alongside the app. Because the phone is wired, if the Trax's Bluetooth doesn't
connect during Android Auto, switch that profile's context to **State > Power > USB (Any)**.

## 4. Quick test without the car

Tasker > Tasks > open each task > press the play button. Point `%BRONWYN` at your own number for the
first round, then change it back.
