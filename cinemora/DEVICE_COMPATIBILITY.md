# Device compatibility

What Cinemora runs on, what each device can do, and what has really been tested. "Tested" means tried on that kind of device by a person; the build sandbox has no emulator or devices, so everything below is **not yet tested on a device** unless it says otherwise.

_Last updated: v1.8.0 (Phases 16–19)._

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

## Built in 1.8.0 (not yet tried on the devices)

| Phase | Device | What works and known limits |
| --- | --- | --- |
| 16 | Android TV, Google TV, Fire TV | Listed in the TV launcher with a banner; no touchscreen needed. The same screens as tablets (side rail from 720 dp; a TV is 960 dp wide). With a remote, the focused poster grows and gets an accent outline. In the player, with the controls hidden: centre plays or pauses, left and right skip, up or down shows the controls; with them showing, the D-pad moves between buttons. Not a separate 10-foot design yet: text sizes are the tablet ones, and typing (search, logins) uses the TV's on-screen keyboard. Fire TV has no Google Play services, so Cast isn't offered there (it doesn't need it). |
| 17 | Chromecast / Google TV (Cast) | Player → Tools → Cast lists Cast devices on the Wi-Fi (only searched while that page is open). The Chromecast plays the stream itself with Google's Default Media Receiver; the phone shows a mini bar above the tabs and full controls (seek bar, skip, play/pause, stop). Progress is saved every 15 s. Offered only for links that need no login header: debrid and most add-on links yes; Jellyfin/Emby/Plex (login header), SMB, WebDAV with a password and phone files no. Subtitles stay on the phone (not sent). Older Chromecasts can't play some MKV, HEVC or DTS files; the controller says when it couldn't play. Needs Google Play services. |
| 18 | Phone as remote, Screen Handoff | Settings → Sync & backup → Cinemora Connect. Turn on "Visible to my devices" on both; on the TV choose Pair a device; on the phone choose Pair next to the TV and type the 6-digit code the TV shows. Then: Remote (play/pause, skip, ±10 min, stop, with the title and position) and, in the player's Tools, "Play on another device": the other device finds its own stream with its own add-ons and debrid account and continues at the same second, after a 4-second "Not now" card. Only films and series from add-ons (IMDb ids) can be handed off; server items and files stay put. Cinemora must be open on the receiving device. |
| 19 | Continuity sync | Paired devices exchange library and watch history when Cinemora opens and one is on the Wi-Fi (a 12-second look, at most every 15 minutes), after pairing, and with "Sync now". Optional sync file: one encrypted file (`cinemora-sync.bin`) in your own WebDAV/Nextcloud folder, for devices on different networks; synced when the app opens (every 15 min at most) and with "Sync now". The newest change of each title wins; removing a title from Watchlist or Favourites now travels too. Not synced: settings, add-ons, logins, keys, stream links, and "Remove from Watch" (history removals). |

**Security of Cinemora Connect:** pairing uses a fresh P-256 key exchange with a commitment and a 6-digit code (one guess in a million per attempt; a wrong code ends the attempt). Every message after that is AES-256-GCM with fresh keys per connection and message counters. Only local addresses are answered, and a device listens only while Cinemora is open with Connect on. Pairing keys are stored Keystore-encrypted. No account and no Cinemora server.

## Not planned from this codebase
These need other tools, codebases and devices, and can't be built or tested here: iPhone, iPad, Apple TV, AirPlay, Mac, Windows, Linux desktop, web app, Samsung Tizen, LG webOS, Roku, consoles, VR headsets, a Cinemora Hub server. Android Auto: Google doesn't allow video in the car, and an audio-only film mode isn't planned.
