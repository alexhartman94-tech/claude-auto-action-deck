# Claude Auto: Action Deck, Family v1

A personal Android Auto app for the Galaxy S26 Ultra + 2025 Chevy Trax (11-inch screen).
One screen, five rows, built to the design Muse froze on Dec 5, 2026:

| Row | Title | What it does |
| --- | --- | --- |
| 1 | Pickup 3:00–3:30 PM | Status only. Countdown before 3:00, amber "window is open" 3:00–3:30 on weekdays, green "Picked up" after Mark Arrived inside the window |
| 2 | Mark Arrived | Texts Bronwyn "I'm here" with the time and a Maps link (via Tasker), then turns green |
| 3 | Message Bronwyn | Opens 3 presets: "On my way", "Running a few minutes late", "Got them — heading home" |
| 4 | Kids Audio | Toggle: family playlist on, back to solo audio off |
| 5 | Heading Home | Texts "Heading home", then turns green |

Tap states reset when Android Auto disconnects and at midnight. The app holds no SMS, location
or audio permissions; Tasker does all of that (see `tasker/TASKER_SETUP.md`).

**Status: written, not yet compiled or run.** The build environment used to write it could not
download the Android SDK, so the first build happens on GitHub or in Android Studio. Expect one
round of small fixes after the first build and first drive.

Tech: Kotlin, Android for Cars App Library 1.7.0 (stable), IoT category, `ListTemplate`,
min Car App API level 1, Android minSdk 29, compileSdk 35.

---

## Step 1: Build the APK (pick one)

### Option A: GitHub cloud build (no computer needed after setup)
1. Create a **private** GitHub repository and upload everything in this folder
   (or ask Claude to create it once GitHub is connected).
2. Optional but recommended: add the four `CA_*` secrets from `GITHUB_SECRETS.txt` in the separate **signing** folder (never upload that folder to the repo)
   (Settings > Secrets and variables > Actions). With them, every build carries the same signature,
   so new versions install over old ones. Without them, uninstall before each update.
3. Actions tab > **Build Claude Auto APK** > Run workflow. When it finishes, download the
   `claude-auto-apk` artifact on your phone and unzip it to get `app-debug.apk`.

### Option B: Android Studio on a computer
1. Install Android Studio (current stable), open this folder, let Gradle sync.
2. Build > Build App Bundle(s) / APK(s) > Build APK(s).
3. The APK is at `app/build/outputs/apk/debug/app-debug.apk`.

## Step 2: Install so Android Auto will show it

Android Auto only lists Car App Library apps it believes came from Google Play. Its
"Unknown sources" developer setting does **not** cover this kind of app.

Before installing: Settings > Security and privacy > **Auto Blocker** > off (turn it back on after).
Keep **Maximum restrictions** off afterward, because on One UI 9 it blocks USB, including wired Android Auto.

### Route 1 (quick try, needs a computer): ADB with Play attribution
```
adb install -i com.android.vending app-debug.apk
adb shell dumpsys package com.claudeauto.actiondeck | grep -i installer
```
You want `installerPackageName=com.android.vending`. Reports say some Android 17 builds still
record `initiatingPackageName=com.android.shell`, and Android Auto may then ignore the app.
**Check:** phone Settings > Android Auto > Customize launcher. If "Claude Auto" is listed, you're done.
If not, use Route 2.

### Route 2 (phone only): UnknownAuto
1. Install **Shizuku** from Google Play. Start it using **Wireless debugging** (Developer options >
   Wireless debugging > Pair device with pairing code; enter the code in Shizuku's notification). The
   phone must be on Wi-Fi.
2. Install **UnknownAuto** from its GitHub releases page
   (https://github.com/GitMag/UnknownAuto). Allow it in Shizuku ("Allow all the time").
3. In UnknownAuto, choose `app-debug.apk` and install. On some Android 17 builds it asks for a
   second **Update** tap to keep the Play mark; accept it.
4. Check Customize launcher as above, and the `dumpsys` line if you have a computer handy.

### Route 3 (daily use, later): Play internal testing
Create a Google Play developer account ($25 one-time), create the app, opt in to the Android Auto
form factor, upload a release build to the **Internal testing** track, add yourself as a tester and
install from Play. No form-factor review on internal tracks, updates arrive through Play, and it
won't break if sideload tricks stop working.

## Step 3: Tasker

Follow `tasker/TASKER_SETUP.md` (about 20 minutes). Test each task from Tasker with the play button
first, pointing `%BRONWYN` at your own number.

## Step 4: On-car test plan (parked first)

1. Plug in, open Android Auto, find **Claude Auto** in the launcher, move it to the first row.
2. Tap each row with `%BRONWYN` set to your own number. Confirm the text arrives and the row turns green.
3. Open Message Bronwyn, send one preset, confirm you land back on Family showing "Sent".
4. Toggle Kids Audio on and off; confirm the right audio starts.
5. Unplug and replug; rows 2, 3 and 5 should be neutral again.
6. Set `%BRONWYN` back to Bronwyn's number.

**Photograph for Muse** (phone camera, screen only):
- Family tab before the window (countdown)
- Family tab inside the window (amber clock)
- Family tab after Mark Arrived (green)
- Family tab while parked (check whether extra rows appear)
- The preset list screen
- The same Family screen in daylight and at night (tints must survive both)

Also note: how many rows show while driving, whether second lines get cut off, and anything slow.

## Troubleshooting

| Symptom | Try |
| --- | --- |
| Claude Auto missing from Customize launcher | Installer attribution failed: reinstall with Route 2. Then force-stop Android Auto and reconnect. |
| Android Auto drops or won't connect on One UI 9 | Update Google Play services and Android Auto from Play; Settings > Apps > Android Auto > Storage > Clear cache; check Auto Blocker Maximum restrictions is off; try another short USB-C cable. |
| Tap does nothing | Tasker battery set to Unrestricted? Profile action spelled exactly (e.g. `claudeauto.ARRIVED`)? Toast "Tasker isn't installed" means the app can't see Tasker. |
| Text sends but no Maps link | Tasker location permission must be "Allow all the time"; raise Get Location timeout. |
| Kids Audio opens the app but doesn't play | Increase the Wait before Media Control; grant Tasker "Appear on top". |
| App crashes on open | Note the time and send Claude the crash line from `adb logcat -b crash` if a computer is handy. |

## Files

- `app/src/main/AndroidManifest.xml`: IoT-category `CarAppService`, `minCarApiLevel`, accent theme, Tasker package visibility
- `ActionDeckService.kt`: service, host validation (any host in debug builds, Google hosts only in release), session reset on disconnect
- `FamilyScreen.kt`: the five-row Family list
- `PresetScreen.kt`: the three Bronwyn presets
- `DeckState.kt`: tap timestamps, midnight and disconnect resets
- `PickupWindow.kt`: weekday 3:00–3:30 PM window and countdown
- `TaskerBridge.kt`: broadcast actions sent to Tasker
- `Ui.kt`: icon tints (Muse's palette) and time formatting
- `.github/workflows/build.yml`: cloud build
