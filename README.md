# Glasses Boost

A tiny Android app (about 60 KB, no internet permission) that makes Bluetooth audio glasses louder and clearer in noisy places.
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

## Why it gets louder without crackling
Tiny speakers can't play deep bass, so cutting it frees up loudness for voices. Compression brings quiet parts up,
and the limiter holds peaks just under full scale. With the phone at full volume, the glasses' own amplifier is the hard limit.

## Install
Download `Glasses-Boost-1.0.apk` from [Releases](../../releases), open it, and allow installs from your browser if asked.
Requires Android 9 or newer.

Permissions are all install-time: modify audio settings, a foreground service, and start at boot. It has no internet, Bluetooth or location access.

## Build
`./gradlew assembleRelease` (JDK 17–21).
