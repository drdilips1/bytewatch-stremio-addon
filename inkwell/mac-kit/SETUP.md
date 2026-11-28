# Audiohub on your Mac: build and publish without GitHub

GitHub used to do four jobs: keep the code, build the Android app, build the iPhone app,
and host the web app and app updates. This kit moves all four to things you own:

| Job | Before | Now |
|---|---|---|
| Keep the code | GitHub | This Mac (plus `backup.sh` to a Drive or iCloud folder) |
| Build the Android app | GitHub Actions | `build-android.sh` on the Mac |
| Build the iPhone app | GitHub Actions (Mac runner) | `build-ios.sh` on the Mac (Xcode) |
| Web app, app updates, SideStore, StoryShots, speech models | GitHub Pages and releases | Cloudflare: Pages (web app) + R2 (downloads at `dl.audiohubapp.com`) |

Claude keeps doing the coding. With the Claude desktop app's **Remote Control** turned on, a
Claude session can work in the code folder on this Mac and run these scripts when you
say **"Build"**.

> **On the 2017 MacBook Pro (macOS 13 Ventura, Intel):** the Android app, the web app and
> the downloads all work. The iPhone app can't be built: Ventura's newest Xcode (15) is too
> old for the app's Capacitor 8. Skip step 4 and `build-ios.sh`, and build the iPhone app
> on Codemagic (10c) or another Mac (10b) instead. The first
> Android build takes about 20–30 minutes on this Mac, and later ones are quicker.

Set-up takes about an hour, once. Every step is done in **Terminal**, one line at a time.

---

## 1. Basic tools

```
xcode-select --install
/bin/bash -c "$(curl -fsSL https://raw.githubusercontent.com/Homebrew/install/HEAD/install.sh)"
brew install node@22 git
brew link --overwrite node@22
```

Check: `node -v` shows `v22…`.

On Ventura, Homebrew may say this macOS version isn't fully supported. That's fine as long
as each install finishes. If one fails, use the official installer instead: Node 22 from
nodejs.org (the macOS .pkg), and Java 21 from adoptium.net (Temurin 21, macOS x64 .pkg).

## 2. Java 21 (for the Android build)

```
brew install --cask temurin@21
/usr/libexec/java_home -v 21
```

The second line prints a folder path. If it prints an error, the install didn't finish.

## 3. Android build tools (no Android Studio needed)

```
brew install --cask android-commandlinetools
yes | sdkmanager --licenses
sdkmanager "platforms;android-36" "build-tools;35.0.0" "platform-tools"
```

`platform-tools` gives you `adb`, which installs an APK on a phone over USB.

## 4. Xcode (for the iPhone app; skip on Ventura or if you only want Android)

1. Install **Xcode** from the App Store. It's about 10 GB.
2. Open Xcode once and let it install its components.
3. Run these:

```
sudo xcode-select -s /Applications/Xcode.app
sudo xcodebuild -license accept
xcodebuild -downloadPlatform iOS
```

## 5. Restore the code

You have the backup file `bytewatch-stremio-addon.bundle` (in Downloads, say). The cloud
copy it came from holds the recent history only, so a plain `git clone` of it fails with
"remote did not send all necessary objects". Tell git where the history starts instead:

```
git init -b start ~/Code/bytewatch-stremio-addon
cd ~/Code/bytewatch-stremio-addon
echo 4dcf5c247e8c5bc8f14642708a42549e8a8638ae > .git/shallow
git fetch ~/Downloads/bytewatch-stremio-addon.bundle 'refs/heads/*:refs/heads/*'
git checkout claude/books-tbm-apk-enhancement-h1p51j
cp inkwell/mac-kit/kit.env.example ~/.audiohub-kit.env
```

This copy has no link to GitHub, so nothing tries to push there while the account is flagged.
Open `~/.audiohub-kit.env` with `open -e ~/.audiohub-kit.env` and check the settings. The
defaults are fine if you follow this guide.

## 6. The Android signing key (important)

An update only installs over the app already on a phone when both are signed with the
**same key**. If it's a different key, Android refuses: "App not installed".

**First, look for the key you already have.** It was made in a Claude session on 24 Sep 2026.
These commands search the Mac and the usual cloud folders:

```
find ~ \( -name "*.jks" -o -name "*.keystore" \) -not -path "*/node_modules/*" 2>/dev/null
```

The key isn't the `dermscholar.keystore` or `app.keystore` you may see. Those belong to the
other apps.

**If you find it,** put it where the kit looks, then save its password in the Mac's Keychain.
The last command asks you to type the password, so it never shows on screen or in chat:

```
mkdir -p ~/AudiohubKeys && chmod 700 ~/AudiohubKeys
mv /path/to/the/file.jks ~/AudiohubKeys/inkwell.jks
security add-generic-password -s audiohub-keystore -a inkwell -w
```

GitHub's build used the password `inkwell-ci` unless you changed it.

**If you can't find it,** make a new permanent key, once:

```
mkdir -p ~/AudiohubKeys && chmod 700 ~/AudiohubKeys
keytool -genkeypair -keystore ~/AudiohubKeys/inkwell.jks -alias inkwell -keyalg RSA -keysize 4096 -validity 20000 -dname "CN=Audiohub"
security add-generic-password -s audiohub-keystore -a inkwell -w
```

Use the same password for both prompts. Each phone then needs to uninstall Audiohub once and
install the new APK, because Android won't take the new key over the old one. Before
uninstalling, open **Settings → Backup** in Audiohub, copy the backup somewhere safe, and
import it again after reinstalling.

**Back the key up in two places**, for example a USB stick and a password manager
(1Password and Bitwarden can store files). If this file is lost, every future update needs
another uninstall. Never put it in the code folder (`.gitignore` blocks `*.jks` anyway),
in chat, or in a cloud session.

## 7. Cloudflare (free)

1. Create an account at dash.cloudflare.com.
2. Choose **Add a domain** and enter `audiohubapp.com`. Cloudflare reads your current DNS
   records and gives you two nameservers.
3. At the company you bought the domain from, replace its nameservers with Cloudflare's.
   Switching can take from minutes to a day.

Then sign in from Terminal. A browser window opens; no token is copied anywhere:

```
cd ~/Code/bytewatch-stremio-addon/inkwell
npx --yes wrangler@4 login
npx --yes wrangler@4 r2 bucket create audiohub-downloads
npx --yes wrangler@4 r2 bucket cors set audiohub-downloads --file mac-kit/r2-cors.json
npx --yes wrangler@4 pages project create audiohub-web --production-branch main
```

Then two clicks in the dashboard:

- **R2 → audiohub-downloads → Settings → Custom Domains → Connect domain** →
  `dl.audiohubapp.com`.
- **Workers & Pages → audiohub-web → Custom domains → Set up** → `listen.audiohubapp.com`.
  Cloudflare replaces the old record that pointed at GitHub.

R2 may ask for a card. The free tier gives 10 GB of storage, and downloads are free; the
app's files use well under 1 GB.

If you'd rather not move the domain, turn on the bucket's **r2.dev public URL** instead, and
put that address in `DL_BASE` in `~/.audiohub-kit.env`. Then tell Claude, because the app
needs that address built in.

## 8. First run

```
cd ~/Code/bytewatch-stremio-addon/inkwell/mac-kit
./publish.sh models
./build-android.sh --publish
./publish.sh web
./build-ios.sh --publish      # not on Ventura
```

What each line does:

1. `./publish.sh models` uploads the speech-recognition models, once.
2. `./build-android.sh --publish` builds 1.0.300 and makes it the update.
3. `./publish.sh web` updates the web app at listen.audiohubapp.com.
4. `./build-ios.sh --publish` builds the iPhone app, if Xcode is installed.

**Phones on an older build** look for updates on GitHub only, so they won't see 1.0.300.
Install this first one by hand: send `~/AudiohubBuilds/Inkwell-v1.0.300.apk` to the phone
(Drive, WhatsApp, or `adb install -r`). From then on, updates arrive in the app as before.

**SideStore / AltStore:** add the source `https://dl.audiohubapp.com/ios/altstore.json`.

## 9. Let Claude work on this Mac

1. Install the **Claude** desktop app and sign in.
2. Go to **Settings → Claude Code → Remote Control** and add the folder
   `~/Code/bytewatch-stremio-addon`.
3. Keep the Mac awake while you work. Run `caffeinate -d` in a Terminal window, or turn on
   *Prevent automatic sleeping* in System Settings.

In a Claude Code session (phone or web), ask it to use the Mac folder. You approve that
once. Claude then edits, tests and runs the scripts there, and you say **"Build"** as
before.

## 10. Every day

| You want | Run (or say "Build" to Claude) |
|---|---|
| Try an Android build on your phone | `./build-android.sh`, then `adb install -r ~/AudiohubBuilds/Inkwell-v1.0.N.apk` |
| Send the update to every Android phone | `./build-android.sh --publish` (or `./publish.sh android` for the last build) |
| Update the web app | `./publish.sh web` |
| New iPhone build | `./build-ios.sh --publish` |
| Back up the code | `./backup.sh "$HOME/Library/Mobile Documents/com~apple~CloudDocs/Audiohub backups"` |

Back up after each day's work. The Mac is now the only full copy of the code.

## 10b. iPhone builds on another Mac (every few weeks)

The 2017 MacBook Pro can't build the iPhone app, but a newer Mac can do just that part.
It needs macOS 15 or newer and about 40 GB free. Your Mac still does the publishing, so
the other Mac needs no signing key, Keychain entry or Cloudflare sign-in.

**Once, on the other Mac** (about an hour, mostly the Xcode download):

1. Make a separate user for this: **System Settings → Users & Groups → Add User**, for
   example "Audiohub". It keeps Xcode and the code away from the owner's own files.
2. Sign in as that user, and do steps 1 and 4 above (basic tools, then Xcode).
3. AirDrop a fresh backup from your Mac (`./backup.sh`, then the newest file in
   `~/AudiohubBuilds/backups`), then restore it:

```
mkdir -p ~/Code
git init -b start ~/Code/bytewatch-stremio-addon
cd ~/Code/bytewatch-stremio-addon
echo 4dcf5c247e8c5bc8f14642708a42549e8a8638ae > .git/shallow
git fetch ~/Downloads/bytewatch-stremio-addon-*.bundle 'refs/heads/*:refs/heads/*'
git checkout claude/books-tbm-apk-enhancement-h1p51j
cp inkwell/mac-kit/kit.env.example ~/.audiohub-kit.env
```

**Every few weeks** (about 15 minutes):

1. On your Mac, run `./backup.sh` and AirDrop the new backup file to the other Mac.
2. On the other Mac, bring in your latest changes:

```
cd ~/Code/bytewatch-stremio-addon
git pull --ff-only ~/Downloads/bytewatch-stremio-addon-*.bundle claude/books-tbm-apk-enhancement-h1p51j
```

   If several backups are in Downloads, name the newest file exactly instead of using `*`.
3. Build: `inkwell/mac-kit/build-ios.sh`. It ends by printing where the `.ipa` file is,
   in `~/AudiohubBuilds`.
4. AirDrop that `.ipa` file to your Mac, and move it into `~/AudiohubBuilds`.
5. On your Mac, run `./publish.sh ios`. SideStore offers the update on the iPhone.

**With your paid Apple developer account,** sign the app with it in SideStore or AltStore.
The app then lasts a year between re-signs, not the 7 days a free Apple ID gives.

## 10c. iPhone builds on Codemagic (free, no second Mac)

Codemagic lends you a Mac in the cloud: 500 free minutes a month on a personal account,
and one iPhone build takes about 15. It builds from a git host, so the app goes to a
**private** GitLab project. Only the `inkwell` folder goes up (about 16 MB), not the other
apps. Builds start only when you press the button.

**Once (about 30 minutes):**

1. Make a free account at gitlab.com. Turn on two-factor sign-in with an authenticator app.
2. Create a **private** project called `audiohub`, without a README.
3. Give this Mac a key for GitLab. Press Enter at each question:

```
ssh-keygen -t ed25519 -f ~/.ssh/gitlab -C "audiohub mac"
printf 'Host gitlab.com\n  IdentityFile ~/.ssh/gitlab\n' >> ~/.ssh/config
pbcopy < ~/.ssh/gitlab.pub
```

   Then in GitLab, go to **your avatar → Edit profile → SSH Keys → Add new key**, paste,
   and save. That's the *public* half; the private half never leaves the Mac.
4. Send the app up. Put your GitLab username in place of `YOU`:

```
cd ~/Code/bytewatch-stremio-addon
git remote add gitlab git@gitlab.com:YOU/audiohub.git
git subtree split --prefix=inkwell -b audiohub-only
git push gitlab audiohub-only:main
```

5. Sign up at codemagic.io with **GitLab**, and keep it as a personal account (the free
   minutes don't apply to Teams). Choose **Add application → GitLab → audiohub**, then
   **codemagic.yaml**. The build file is already in the code.

**Every few weeks:**

1. Send the latest code (the split only adds what's new):

```
cd ~/Code/bytewatch-stremio-addon
git subtree split --prefix=inkwell -b audiohub-only
git push gitlab audiohub-only:main
```

2. In Codemagic, open **audiohub → Start new build → iPhone app**. It takes about 15 minutes.
3. Download the `.ipa` from the build's **Artifacts** into `~/AudiohubBuilds`.
4. Run `inkwell/mac-kit/publish.sh ios`. SideStore offers the update.

**Staying safe:** keep the project private, start builds by hand a few times a month, and
don't store any passwords in Codemagic. An unsigned build needs none, and Cloudflare is
uploaded to from your Mac.

## 11. Staying safe this time

- **Batch the builds.** Collect changes and build about once a day, not after each fix.
  Cloudflare doesn't mind, but it keeps the habit for when GitHub returns.
- **Keep private things private.** This Audiohub has MyAnonamouse, Mobilism and tracker
  code. It's fine on your own Mac and Cloudflare account, which aren't public listings. The
  public store app is AudioYam (`store-edition/`), and only that one goes to Play or the
  App Store.
- **Protect the accounts.** Use an authenticator app or a passkey for Cloudflare and Apple
  (not SMS). Keep the signing key and the Keychain password offline.
- **No secrets in chat.** Passwords go in the Keychain, and Cloudflare signs in through the
  browser. If Claude ever needs a key, it shows a secure form; it never asks in the
  conversation.

## When GitHub is back

Nothing here needs undoing. The app checks Cloudflare and GitHub and takes whichever has
the newer build.

To push the work done in the meantime:

```
git remote add github https://github.com/drdilips1/bytewatch-stremio-addon.git
git push github claude/books-tbm-apk-enhancement-h1p51j
```

## If something goes wrong

| Message | Fix |
|---|---|
| `Java 21 not found` | Step 2 |
| `Android SDK not found` | Step 3; or add `ANDROID_HOME=/path` to `~/.audiohub-kit.env` |
| `Signing key not found` / `password isn't in the Keychain` | Step 6 |
| `App not installed` on the phone | The APK has a different key from the app on the phone. See step 6 |
| `wrangler … Authentication error` | `npx --yes wrangler@4 login` again |
| The phone doesn't offer the update | Open `https://dl.audiohubapp.com/app/latest.json` in a browser; it should show the new version |
