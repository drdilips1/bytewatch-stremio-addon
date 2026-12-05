# Device compatibility

What Cinemora runs on, what each device can do, and what has really been tested. "Tested" means tried on that kind of device by a person; the build sandbox has no emulator or devices, so everything below is **not yet tested on a device** unless it says otherwise.

_Last updated: v1.7.0 (Phase 15)._

## Supported now

| Device | Status | Notes |
| --- | --- | --- |
| Android phones (Android 8.0+, API 26) | Built, not device-tested in the sandbox | Main target. The user tests on a Samsung phone. |
| Android tablets and foldables (open) | Built (1.7.0) | Side rail from 720 dp wide; title page split from 760 dp. Checked with screenshot tests at 1280×800 dp only. |
| USB-C / HDMI screens | Built (1.7.0) | Needs a phone that outputs video over USB-C (DisplayPort alt mode, e.g. Galaxy S-series/DeX) or an HDMI adapter. Without "Play on screen", Android simply mirrors the phone. |
| Bluetooth headphones and earbuds | Built (1.7.0) | Media buttons through the media session; pause on disconnect; resume on reconnect within 10 min (setting). |
| Lock screen and notification controls | Built (1.7.0) | Only while the player is open. Play from the lock screen is ignored on purpose (no sound-only video behind a locked phone). |
| Wear OS / Galaxy Watch | Built (1.7.0), no watch app | Watches show the phone's media controls (play/pause, skip). There is no Cinemora watch app. |

## Capabilities shown in Settings → This device
Name, phone/tablet/TV, the screen's HDR formats (HDR10, HLG, Dolby Vision, HDR10+), video formats with a hardware decoder (HEVC, AV1, VP9, Dolby Vision), picture-in-picture, connected screen. These are what Android reports; some phones report formats they then struggle with.

## Proposed (not started; each waits for "Build")

| Phase | Device | Plan and known limits |
| --- | --- | --- |
| 16 | Android TV, Google TV, Fire TV | Same app, separate 10-foot interface, D-pad focus, TV player, launcher banner. Screenshot-tested at TV size only until tried on a TV. |
| 17 | Chromecast / Google TV (Cast) | Media3 Cast. Debrid links cast fine. Jellyfin/Plex would need the login inside the link (asked first). SMB and phone files not offered (the phone would have to serve them). Older Chromecasts can't play some MKV/HEVC/DTS files. |
| 18 | Phone as remote, Screen Handoff | Cinemora to Cinemora on the same Wi-Fi, paired with a 6-digit code, encrypted, never reachable from the internet. The receiving device finds its own stream with its own debrid login; links and logins never travel. |
| 19 | Continuity sync | Between paired devices on Wi-Fi; optional encrypted sync file in your own WebDAV/Nextcloud folder. No Cinemora account or server. |

## Not planned from this codebase
These need other tools, codebases and devices, and can't be built or tested here: iPhone, iPad, Apple TV, AirPlay, Mac, Windows, Linux desktop, web app, Samsung Tizen, LG webOS, Roku, consoles, VR headsets, a Cinemora Hub server. Android Auto: Google doesn't allow video in the car, and an audio-only film mode isn't planned.
