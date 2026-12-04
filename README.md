# Bytewatch Stremio Addon

A Node.js-powered Stremio addon that scrapes multiple streaming sites using Puppeteer. It integrates them into the Stremio ecosystem through a single stream handler.

---

## Features

- Scrapes multiple providers from a single file
- Real browser scraping via `puppeteer-real-browser`
- Stremio addon-compatible manifest & stream handler
- Caching using `node-cache`
- Logging using `winston`

---

## Project Structure

```
bytewatch-stremio-addon/
│
├── index.js                # Entry point: defines manifest and stream handler
├── unified-extractor.js   # Centralized scraper logic for multiple providers
├── logger.js              # Logger setup using Winston
├── app/                   # ByteWatch Player web app (served at /app/)
├── android/               # Android / Android TV app (ExoPlayer) wrapping app/
├── package.json           # Metadata and dependencies
└── README.md              # Documentation
```

---

## ByteWatch Player (web app)

A video player app that runs in the browser, in the spirit of [Debrify](https://github.com/varunsalian/debrify). The addon serves it at **`/app/`**, e.g. `http://localhost:7000/app/`. It's a PWA, so you can install it to your home screen (Android, iOS) or desktop.

- **Browse & search:** catalogs and search come from Stremio catalog addons (Cinemeta by default)
- **Sources:** asks every installed stream addon (ByteWatch by default) and shows results as they arrive
- **Player:** HLS (hls.js) and MP4/WebM, quality and audio-track switching, subtitles from subtitle addons (SRT is converted to WebVTT), speed, sleep timer, picture-in-picture, keyboard shortcuts (`space` `←` `→` `f` `m` `p` `n` `0` `Esc`)
- **Resume & library:** continue watching, watched marks, My List and next episode, all stored in the browser
- **IPTV / direct links:** load an M3U playlist from a URL or a file, or paste any video link
- **External player:** sends the stream to VLC/MX Player on Android or VLC on iOS, and saves an `.m3u` file on desktop for streams the browser can't decode (MKV/HEVC/AC3)
- **Any Stremio addon:** add or remove addons by manifest URL on the *Addons* page. Torrent-only addons need a debrid service set up in the addon so it returns direct links.

The app is plain HTML/CSS/JS in `app/`, with no build step.

### Android app (APK)

`android/` wraps the same screens in a native Android app for phones and Android TV. Videos play in **ExoPlayer** (Media3) instead of the browser, so MKV, HEVC, AC3 and other formats the browser can't handle play too. It also has subtitles, audio/subtitle track selection, speed, picture-in-picture and remote/D-pad support.

- **Download:** each push builds the APK in GitHub Actions (*Actions → Android APK → artifact*). Pushes to the default branch also publish it to the `latest` release.
- **Your ByteWatch server:** set the repository variable `BYTEWATCH_URL` (e.g. `https://your-app.onrender.com`) so it's a default addon, or add it on the app's *Addons* page.
- **Updates:** without a release key, builds are signed with a throwaway debug key, and you'll have to uninstall before installing a newer build. To avoid that, add the secrets `SIGNING_KEYSTORE_BASE64`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS` and `SIGNING_KEY_PASSWORD`.
- **Build locally** (JDK 17+ and the Android SDK): `cd android && ./gradlew assembleRelease`. The APK ends up at `android/app/build/outputs/apk/release/app-release.apk`.

---

## Requirements

### To Run Locally

- Node.js v18+ recommended
- npm (Node package manager)
- At least 1GB RAM (Puppeteer launches a browser)

### To Run Remotly 
 - A free Github account
 - A free render account OR a free vercel account

---

## Installation (Local Development)

1. **Clone the repository**
   ```bash
   git clone https://github.com/93bx/bytewatch-stremio-addon.git
   cd bytewatch-stremio-addon
   ```

2. **Install dependencies**
   ```bash
   npm install
   ```

3. **Run the addon**
   ```bash
   node index.js
   ```

4. **Test locally**
   Open your browser:
   ```
   http://localhost:7000/manifest.json
   ```

5. **Add it to Stremio**
   - Open Stremio desktop app
   - Go to: **Add-ons > Paste the URL in the search bar**
   

There are currently two such clients that you can test with:
    Stremio v4.4.10+
    Stremio Web Version
Note: if you want to load an addon by URL in Stremio, the URL must either be accessed on 127.0.0.1 or support HTTPS.

## Installation (Remote)

## 🚀 Deploy Your Own Instance (One-Click)

### Option 1: Deploy to Render (Recommended)
[![Deploy to Render](https://render.com/images/deploy-to-render-button.svg)](https://render.com/deploy?repo=https://github.com/93bx/bytewatch-stremio-addon)

### Option 2: Deploy to Vercel
[![Deploy with Vercel](https://vercel.com/button)](https://vercel.com/new/clone?repository-url=https%3A%2F%2Fgithub.com%2F93bx%2Fbytewatch-stremio-addon)

### Manual Deployment Options

#### Deploy to Render Manually
1. Sign up at [render.com](https://render.com)
2. Click "New Web Service"
3. Click "Public Git Repository" and paste the Github link > [Github repo link](https://github.com/93bx/bytewatch-stremio-addon) 
4. Set environment variable: `PORT = 10000`
5. Deploy!

#### Deploy to Vercel Manually
1. Fork this repository
2. Sign up at [vercel.com](https://vercel.com)
3. Click "New Project"
4. Import your forked repository
5. The environment variables will be set automatically from vercel.json
6. Deploy!

After deploying the app, paste the deployment URL in Stremio's searchbar to add it.

---

## Notes

- All scrapers are defined in `unified-extractor.js`.
- Logs will print to console using Winston (with timestamp and levels).
- Caching is in-memory using `node-cache` to improve performance and avoid repeat scraping.
- Puppeteer requires a headless-compatible environment — avoid deploying on memory-constrained VMs without swap.

---

## License

ISC License. Use freely and modify as needed.