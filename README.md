# OpenWatchClicker

Change presentation slides by twisting your wrist while wearing a Galaxy Watch (Wear OS 3+).

```
 Galaxy Watch              Android phone                     Laptop
 ┌───────────┐  Wearable  ┌──────────────────────┐ Bluetooth ┌──────────────┐
 │ gyroscope │  message   │ React Native UI      │ keyboard  │ PowerPoint / │
 │ → twist   │ ─────────► │ + native module:     │ ────────► │ Slides / PDF │
 │ detector  │  next/prev │   acts as a BT       │ → / ←     │ (no install) │
 └───────────┘            │   keyboard           │           └──────────────┘
                          └──────────────────────┘
```

The laptop just sees a normal Bluetooth keyboard pressing Right/Left arrow,
so it works with any presentation software and needs nothing installed.

## Download

Ready-to-install APKs are built automatically by GitHub Actions on every push to
`main`. Get them from the [Releases](../../releases) page:

- `OpenWatchClicker-phone.apk` → install on your Android phone
- `OpenWatchClicker-watch.apk` → install on the watch: `adb install OpenWatchClicker-watch.apk`
  (after `adb connect <watch-ip>:<port>`, see step 2 below)

Both are test builds signed with the same shared debug key (required so the
phone and watch apps can talk). Use your own release key before publishing.

## Project layout

| Folder | What | Language |
|---|---|---|
| `App.tsx`, `specs/` | Phone app UI and the bridge definition | React Native (TypeScript) |
| `android/app/src/main/java/com/openwatchclicker/` | Bluetooth keyboard, background service, watch listener | Kotlin (native module) |
| `wear/` | Watch app: gesture detection, on-wrist check, vibration | Kotlin (separate Android Studio project) |

**Why parts are native:** React Native doesn't run on Wear OS, and no RN library
can make a phone act as a Bluetooth keyboard. Both need direct Android APIs.

## Requirements

- Node 22+, Android Studio (recent), JDK 17
- Android phone with **Android 9+** (Bluetooth keyboard mode needs it)
- Galaxy Watch4 or newer, paired to that phone
- Laptop with Bluetooth (Windows, macOS, Linux, ChromeOS)

## 1. Run the phone app

```bash
npm install
npx react-native run-android      # phone connected with USB debugging on
```

## 2. Run the watch app

1. On the watch: Settings → About watch → Software → tap *Software version* 5×
   to unlock Developer options. Then Developer options → turn on **ADB debugging**
   and **Debug over Wi-Fi**. Note the IP:port shown.
2. Connect: `adb connect <watch-ip>:<port>` (accept the prompt on the watch).
3. Open the `wear/` folder in Android Studio, pick the watch as the device, press Run.

> The phone and watch apps **must** share the same app ID (`com.openwatchclicker`)
> and signing key, or they can't talk. Both are already set up to use
> `android/app/debug.keystore`. For a release build, sign both with the same release key.

## 3. First-time pairing with the laptop

1. Phone app → **Start** → allow Bluetooth permissions.
2. Tap **Make phone visible**.
3. Laptop → Bluetooth settings → Add device → choose your phone.
   (If the phone was already paired with this laptop before, *remove* it on
   the laptop first and pair again, so the laptop learns it's a keyboard.)
4. Back in the phone app, tap the laptop in the list → **Connected**.
5. Test with the **◀ Prev / Next ▶** buttons in the phone app.

Next time, just press **Start**; it reconnects to the last laptop automatically.

## 4. Present

1. Open the app on the watch → tap **Gesture** to pick one (see below).
2. Turn on **Presentation mode**.
3. One buzz = Next, two buzzes = Previous. Feels backwards? Turn on **Swap directions**.
4. Taking the watch off pauses gestures automatically.
5. The on-screen ◀ ▶ buttons on the watch always work as a backup.

You can turn the watch screen off; a "Presenting" indicator stays on the watch
face. Turn Presentation mode off afterwards to save battery.

## Gestures

| Gesture | How | Next / Previous |
|---|---|---|
| **Wrist twist** | Quick forearm twist, like turning a doorknob, then back | one direction / the other |
| **Wrist flick** | Palm down, flick your hand up or down from the wrist | up / down (or swapped) |
| **Side swipe** | Palm down, swipe your hand left or right | one side / the other |
| **Tap watch** | Tap the watch with a finger of your other hand | 2 taps / 3 taps |
| **Pinch (beta)** | Tap thumb and index finger together, arm still | 2 pinches / 3 pinches |

Notes:
- Twist, flick and swipe must be **fast and start from still** — slow, natural
  hand movements are ignored on purpose.
- Taps and pinches only count while the arm is still, so walking won't trigger
  them. The slide changes about half a second after your last tap (the app waits
  to see whether a third tap is coming).
- Pinch detection is experimental: it relies on a tiny vibration through the wrist,
  so it may need **High** sensitivity and won't work equally well for everyone.

## Tuning

The watch screen shows **Peak** (strongest recent movement) and **trigger** (what's
needed). If your gesture's peak doesn't reach the trigger, raise **Sensitivity**;
if slides change by accident, lower it.

Finer tuning lives in `wear/.../Gestures.kt` (`GestureType.createRecognizer`):
rotation thresholds in rad/s, tap thresholds in m/s², timing windows in ms.

## Troubleshooting

| Problem | Fix |
|---|---|
| Phone app says *Watch: Not found* | Make sure the watch is connected in Galaxy Wearable, and both apps are installed from the same machine (same signing key) |
| Laptop pairs but arrows do nothing | Remove the phone from the laptop's Bluetooth list, press Start in the app, then pair again |
| *Could not register as a keyboard* | Some phone makers disable keyboard mode, or another app (e.g. a remote-keyboard app) holds it. Close other such apps and restart Bluetooth |
| Gestures stop with screen off | Turn off battery optimisation for OpenWatchClicker on the watch (Settings → Apps) |
| Slides jump twice | Raise `COOLDOWN_MS` or lower Sensitivity |

## Ideas for later

- Bezel rotation (Watch4 Classic / touch bezel)
- Long-hold gesture = black screen (send `B` key) or laser pointer
- Vibrate the watch at a time limit (e.g. 2 minutes left)
- Show current slide number / speaker notes on the watch
