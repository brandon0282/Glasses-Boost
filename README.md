# Glasses Boost

A tiny Android app (about 160 KB, no internet permission) for Bluetooth audio glasses: louder and clearer sound in noisy places, battery announcements and history, a finder beep, a left-behind alert, and a smarter long press.
It was tuned for Aiwa AI5015 audio glasses, but works with any Bluetooth headphones or glasses.

## What it does
It applies Android's built-in audio processor to everything the phone plays. The chain is
**boost → 14-band EQ → compressor → limiter**:

| Preset | For |
|---|---|
| **Normal** | The curve measured from the glasses' speakers |
| **Loud** | Noisy places: less bass, more voice clarity, compression |
| **Max** | As loud as the speakers can go before they distort |
| **Custom** | Your own slider settings |
| **Bypass** | Sound left untouched |

- **Quick Settings tile:** tap to cycle the presets. Long-press it to open the app.
- **Only when my glasses are connected:** the effect switches on and off automatically, matched by Bluetooth device name.
- **Sliders:** Boost, Squeeze (compression), Bass cut, Bass, Voice, Clarity and Treble.

## More features
- **Battery announcements:** "Glasses connected. Battery 70 percent." when the glasses turn on, warnings at 20% and 10%, and a **Say battery** button. These keep running with the sound boost switched off.
- **Battery history:** a 7-day graph, plus an estimate of how long a full charge lasts and how much time is left.
- **Charge reminder:** at a time you choose (default 9 PM), a reminder if the glasses are under 30%.
- **Glasses-still-on reminder:** if the glasses stay connected but unused (nothing playing, no call, no button press) for 1 hour (or 30 min, 2 h, 3 h), you get a reminder with **Disconnect** (opens Bluetooth settings; Android doesn't let apps disconnect or switch off the glasses themselves), **Keep on** and **Remind in 1 hour**.
- **Left-behind alert:** if the glasses drop off unexpectedly (out of range), the phone alerts you after 20 seconds, with **Open in Maps** (optional: remembers where they were last connected) and **Find glasses**. The same buttons stay on a card at the top of the app until the glasses reconnect. Switching the glasses off with their button doesn't trigger it: the app tells the two apart from the Bluetooth log (a link timeout is logged for out-of-range, nothing for a power-off), which needs the optional log access below.
- **Signal meter:** green / yellow / red bars and dBm next to the battery, read from Android's Bluetooth quality reports (also needs log access).
- **Auto Loud (optional):** while the glasses are connected, the phone's mic measures noise for 1.5 s every 45 s (nothing is recorded) and switches Normal ↔ Loud.
- **Home-screen widget:** battery level, with Say battery, Find and preset buttons.
- **Spoken on/off:** turning the sound boost on or off is announced on the glasses.
- **Find my glasses:** loud warbling beeps on the glasses at full volume until you tap **Stop beeping** (up to 3 minutes; then your volume is put back). If the glasses aren't connected, it listens for 5 minutes and starts beeping as soon as they connect. Also in the notification and widget.
- **Smarter long press:** while music plays, a long press on the glasses can say the battery, the time, or both, skip to the next track, or switch Normal ↔ Loud (your choice). At other times it's passed on to your usual voice app, so nothing else changes. On first use Android asks which app handles the button: pick Glasses Boost, then Always.
- **Button guide:** what each tap and long press does when idle, during music and on a call (measured on a OnePlus Open).
- **Activity log:** a live list of what the app did (connections, battery reports, announcements, presets). Optionally it also shows the glasses' button presses and which app received them; that needs log access granted once from a computer with `adb shell pm grant dev.bws.glassesboost android.permission.READ_LOGS` (on OnePlus, first turn on Developer options → Disable permission monitoring).
- **Check for updates:** opens this repo's latest release.

## Why it gets louder without crackling
Tiny speakers can't play deep bass, so cutting it frees up loudness for voices. Compression brings quiet parts up,
and the limiter holds peaks just under full scale. With the phone at full volume, the glasses' own amplifier is the hard limit.

## Install
Download the latest `Glasses-Boost-x.y.apk` from [Releases](../../releases), open it, and allow installs from your browser if asked.
Requires Android 9 or newer.

Permissions: modify audio settings, a foreground service and start at boot (granted at install), and **Nearby devices** (asked once, only to read the glasses' battery). Optional ones are asked only when you turn on the feature that needs them: **notifications** (left-behind, glasses-still-on and charge alerts), **microphone** (Auto Loud), **location** (remember where the glasses were). Log access (for the Activity log, the signal meter, and telling "switched off" from "left behind") is granted once with adb, never by the app itself; Android then also asks you to allow it each time the app is updated or the phone restarts. No internet access.

Some antivirus apps (e.g. Norton) flag sideloaded apps with these permissions as "suspicious". It's a false positive: the source is all here.

## Build
`./gradlew assembleRelease` (JDK 17–21).
