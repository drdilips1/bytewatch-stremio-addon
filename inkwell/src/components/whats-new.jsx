// "What's new": a short list of what changed, shown once after an update (and from
// Settings any time). Add the newest entry at the top of CHANGES with each build.
import { useEffect, useState } from 'preact/hooks';
import { persisted, useStore, library, progress } from '../lib/store.js';

export const CHANGES = [
  {
    id: '2026-12-02b',
    title: 'Audiobook + ebook you can rely on',
    items: [
      ['📖', 'Audiobook + ebook, checked first', 'The ebook is checked to be this very book (not a summary, another edition or language) before the row is offered — it tries the next source by itself, and doesn’t show the row when none fits.'],
      ['🔁', 'Pairs follow you', 'An audiobook + ebook pair that worked is remembered on your other phone and iPad too.'],
      ['💬', 'Shared quotes play faster', 'Opening a shared quote looks for your copy straight away; without one, a single tap gets the book and plays it from the quote.'],
      ['•', 'Continue listening: swipe', 'Glowing dots instead of the little covers — swipe the card (or tap a dot) to move between your books; tap the heading for the full list.'],
      ['⏱️', 'iPhone text in time', 'Read along and Text on iPhone / iPad keep in time with MP3 books that used to drift a few lines behind.'],
    ],
  },
  {
    id: '2026-12-02',
    title: 'A richer quote widget, simpler read along',
    items: [
      ['🎀', 'Quote widget, new look', 'Warm paper, a ribbon in the highlight’s colour and the book’s cover; Share and Another quote buttons; wide or small. Settings → Appearance → Quote widget: see-through, text size, which colour, how often. Now on iPhone too (home screen and Lock Screen).'],
      ['📖', 'Read along, simpler and smoother', 'One Follow the audio switch while the audiobook plays; the light moves through each sentence instead of waiting at its end and jumping, and “Waiting for speech” only shows after a real silence. Tap a paragraph for Audiobook from here or Read aloud from here.'],
      ['🎛️', 'Player chapter line fixed', 'The chapter button under the title is a full pill again, and the stray little box above the time is gone.'],
      ['📝', 'Text view on TorBox / Real-Debrid books', 'Gets a fresh link when the player’s is old and tries once more, and the transcript’s ebook has to be by the audiobook’s author.'],
      ['📚', 'Library books like Discover', 'Your own copies show the full catalogue page (a folder named after the series is no longer taken for the author).'],
      ['🗂️', 'Smaller things', 'Back closes every sheet; OPDS results sort by title or author, as a list or covers; Select all in the cloud folder picker; the lock screen shows the found cover for phone books.'],
    ],
  },
  {
    id: '2026-12-01b',
    title: 'Reader extras, word-by-word reading, quote widget',
    items: [
      ['🖍️', 'Highlight colours', 'Yellow, green, blue or pink from the selection bar; Notes and the book’s notes filter by colour.'],
      ['⏱️', 'Time left', 'The reader’s bottom line: minutes left in the chapter and the book, from your own reading speed (or the narration when its audiobook plays).'],
      ['🌙', 'Night light and presets', 'Text & look: a warm, dimmer page that can turn on by itself at night, and looks saved as presets — Day, In bed, Big print.'],
      ['📍', 'Page slider', 'Drag the bottom line to preview a page before going there; Your place keeps a Back button.'],
      ['🗣️', 'Read aloud lights each word', 'The word being said is marked as it’s read. iPhone: your Personal Voice in Phone voices.'],
      ['👥', 'Story guide', 'Contents → Story guide: people and places up to where you are, how often and who with — no AI key needed.'],
      ['🎚️', 'Even out loudness', 'Speed sheet (Android): Light / Medium / Strong lifts whispers and tames shouting.'],
      ['💬', 'Quote of the day widget', 'A home-screen widget (Android) with a passage from your highlights, new each day; tap to open the book there.'],
      ['📚', 'Finished books', 'Library → Finished: this year’s totals, by year, days taken, your stars, Recap and Listen / Read again. Taps you can feel: Settings → Appearance.'],
    ],
  },
  {
    id: '2026-12-01',
    title: 'Home shares, Usenet at home, read-along fixes',
    items: [
      ['🏠', 'Home shares (SMB)', 'Settings → Cloud storage → Home shares: your NAS or computer’s shared folder becomes a Library place. Books play straight from it and download for offline.'],
      ['📰', 'Usenet to SABnzbd / NZBGet', 'NZBs from your indexers can go to your own downloader (Home button on a book page). When it’s done, the app rescans your share and the book appears.'],
      ['📖', 'Read along, fixed', 'Contents goes to the right chapter, Audio to here finds the place inside the matching chapter (full-cast editions too), and the light no longer jumps a few lines.'],
      ['🔐', 'Lock-screen buttons and Ask', 'Settings → Playback: up to 3 extra lock-screen buttons (speed, sleep, Ask, bookmark, chapters). Ask opens Driving mode over the lock screen.'],
      ['🎚️', '10-band equalizer per book', 'In the speed sheet: presets like Clear voice or Less hiss, saved for each book. Volume boost goes up in 1 dB steps.'],
      ['🔎', 'Search in a book', 'Player → More → Search: chapter names, heard lines and the ebook’s words, each one jumps to its place.'],
      ['🧩', 'Combine / split and RSS books', 'Join phone books or split one (book ⋯ menu). Paste a feed (LibriVox…) in Discover to add it as one audiobook.'],
      ['🎙️', 'Podcasts redesigned', 'Continue cards per show, a menu on every episode, show pages with Newest / Oldest and Hide played.'],
      ['📚', 'Big textbooks open', 'Very large EPUBs no longer crash the reader; pictures load as you reach them.'],
      ['🕰️', 'A book for this time of day', 'The book you usually play in the evening (or at night) is offered then, in the Continue card.'],
    ],
  },
  {
    id: '2026-11-29',
    title: 'Your place, kept',
    items: [
      ['📍', 'iPhone remembers where you stopped', 'Listening with the screen locked and opening the book the next day no longer takes you back to where the screen went off.'],
      ['💾', 'Backups that really save', 'Settings → Account & sync → Export opens the phone’s Save screen and writes the file (with your keys and logins if you turn that on). Import takes older backup files too.'],
      ['📖', 'Read along from the player', 'When an audiobook has its ebook, the player’s Read button opens it where the narrator is, following along. In the reader, a small strip plays and pauses the audiobook, and tapping it opens the player over your page — Back brings you straight back.'],
      ['🎧', 'Audiobook + ebook together', 'On a book page, “Get both” plays the audiobook and links its ebook in one tap. The ebook shows its download progress, Follow the audio tells you when the ebook isn’t the same book, and summaries come after the real book.'],
      ['⏪', 'Back a little, your way', 'Settings → Playback: choose how far back the book starts after a short pause, a longer one and a day or more. Speeds now go down to 0.5×, and Skip back can be a whole minute.'],
      ['😴', 'Shake to restart the sleep timer', 'Android: a firm shake while the sleep timer runs, or just after it paused the book, starts it again (Settings → Playback).'],
      ['☁️', 'Your books in WebDAV and Dropbox', 'Settings → Your books → Cloud storage: connect Nextcloud, Synology, pCloud (WebDAV) or Dropbox, pick your folders, and their audiobooks stream from there — ebooks open in the reader.'],
      ['🗜️', 'Zipped audiobooks play', 'A TorBox or Real-Debrid audiobook that comes as .zip or .rar is downloaded and unpacked on your phone, then plays (Library → Downloaded keeps it).'],
      ['↕️', 'Rearrange Up next', 'Drag books in Up next by their handle, or choose Play next to put a book at the top.'],
      ['🎙️', 'Free library books, done right', 'LibriVox recordings show their own readers and length, and free library books get nicer covers from Apple Books or Audible.'],
    ],
  },
  {
    id: '2026-11-28',
    title: 'A calmer app, and ebooks with pages',
    items: [
      ['📖', 'Ebooks turn pages like a book', 'In an ebook: the T button → Layout: Pages. Tap the edges or swipe, with page numbers (two pages on a tablet). Coming back after a while? “Previously, in …” recaps what you’ve read, with your own AI key. Long-press and drag the handles to highlight as many words as you like.'],
      ['📚', 'Your own ebook server (OPDS)', 'Settings → Your books → OPDS catalogs: add Calibre-Web, Kavita, Komga, COPS or a library. Browse it, search it, and read its books here. It shows in Library too.'],
      ['🎧', 'Listen from here', 'Reading a book you also have as an audiobook? “Listen from here” in the reader starts the audiobook at the paragraph you’re on, and the text follows along.'],
      ['👉', 'Swipe between tabs', 'Swipe left or right on Home, Discover, Podcasts, Library or Settings.'],
      ['✦', 'One AI button in the player', 'Ask, Explain, Find, X-Ray, Talk and Voice are under the ✦ AI button.'],
      ['📚', 'Tidier book pages', 'The copy you last played is marked, the series shows what’s up next, the publisher and narrator are a tap away, and sources show the best three first.'],
      ['📰', 'Usenet to Premiumize', 'NZBs from your indexers can go to Premiumize as well as TorBox.'],
    ],
  },
  {
    id: '2026-11-25',
    title: 'Your books, remembered',
    items: [
      ['🧭', 'X-Ray with who’s who', 'In the player’s X-Ray: everyone grouped by house or family with their status at your point, what changed since you last listened, the story’s open questions, and a page for each person with their connections — never past where you are.'],
      ['🎙️', 'Whisper Notes', 'More → Voice note: say what you think at a moment of a book. When you reach that moment again, your note is waiting (on this phone only).'],
      ['🗣️', 'Talk to the book', 'Talk in the player: ask out loud (“Who is Gurney again?”), hear a spoiler-safe answer, and the book carries on by itself.'],
      ['⏳', 'Time Machine', 'Library → menu → Time Machine: search everything you’ve heard with Text on, your bookmarks, highlights and saved ideas, across all your books — and go back to that moment.'],
      ['📬', 'Quote postcards', 'Sharing a bookmark adds its chapter, your reaction and a sound-wave strip to the card.'],
      ['🏅', 'Listener challenges', 'Stats: a small set of goals each month — hours, books finished, days in a row, a new author.'],
      ['📂', 'Ebooks in your file manager', 'Android: ebooks you read or save are kept in Downloads/Audiohub/Ebooks — seen in My Files, opened by other apps, kept if you reinstall — and those kept inside the app move there by themselves.'],
      ['🗄️', 'See what takes space', 'Settings → Storage: unpacked Mobilism books (each one, and leftovers from unpacks that failed), downloads, voices, kept ebooks and cache, with a safe Clear for each — your library and progress are never touched.'],
      ['🔁', 'Another copy, not an error', 'Tap a book whose copy is gone (from your TorBox, the phone, a source): Listen and Read now open another copy of it by themselves — on the phone, downloaded, your server, your cloud or a source that has it ready — and the book page lists every source instead of a red error.'],
      ['✨', 'A more polished look', 'Titles and headings in a bookish serif, covers with a spine, a soft shine on cards and buttons, a floating tab bar, clearer quiet text in dark themes and a fine paper grain. Prefer the flat look? Settings → Appearance → Finish → Plain.'],
      ['🗣️', 'Better voices on iPhone and iPad', 'Settings → Voices: every voice on your iPhone or iPad reads your ebooks, the Enhanced and Premium ones too (download them in Settings → Accessibility → Spoken Content → Voices). Listen makes an ebook an audiobook that plays with the screen off.'],
      ['📁', 'Save to the Files app on iPhone', 'Save on an ebook puts it in Files → On My iPhone → Audiohub → Audiohub downloads → Ebooks, and says so.'],
      ['🎵', 'Music stays out', 'With “Show music too” off, songs leave the Home banner at once, and single lossless songs (FLAC / WAV) count as music too.'],
      ['🧹', 'No fan fiction as “the ebook”', 'Fan-written EPUBs that borrow a real book’s title come last, and one that slips through isn’t offered again for that book.'],
      ['📚', 'Free classics', 'Discover → Free: public-domain audiobooks read by volunteers, from LibriVox and Project Gutenberg — pick a language and genre, tap and listen. Nothing to sign up for.'],
      ['🔑', 'Mobilism stays signed in', 'The Mobilism sign-in page now ticks “Remember me” for you — sign in once more and it lasts, instead of logging you out after an hour away.'],
      ['👋', 'Come back to…', 'Home offers a book you left a few weeks ago, with the story so far and your bookmarks.'],
    ],
  },
  {
    id: '2026-11-21b',
    title: 'Steadier in the car, and fixes from your notes',
    items: [
      ['🚗', 'Android Auto with the screen off', 'Skip buttons, picking a book and searching in the car keep working with the phone locked; the car shows “Loading…” with the book’s name while it gets ready instead of “Media isn’t available”.'],
      ['🔎', 'Find and play finds your books', 'Books in your Library, on your Audiobookshelf or in TorBox / Real-Debrid under a longer name (“James Clear - Atomic Habits (2018) [MP3]”) are found and played, not called “not in your library”. A slow server no longer marks a book “Not yours yet”.'],
      ['▶️', 'Press and hold → Play on Home', 'Works for books from Audible and Home’s lists too: your copy if you have one, else the best one from your sources.'],
      ['📖', 'Get the ebook: Knaben first', 'Ebook torrents from Knaben Ebooks come first (fetched through your TorBox / Real-Debrid), then every other source and LibGen — the best three of each, with a cover beside each one; LibGen tries every mirror when one is down.'],
      ['⚡', 'The player opens at once', 'No more opening animation from the mini player (it flickered); the other effects stay.'],
      ['☁️', 'Real-Debrid books on every phone', 'Books sent to Real-Debrid from a topic (Rapidgator and the like) now show on your other phones too — Real-Debrid’s own Downloads list is read, not just this phone’s. And every torrent shows, not only the newest 200.'],
      ['🖼️', 'Each book one tile', 'Covers and the words under them sit in one faint frame — a soft glow in dark mode, a thin warm line in light mode.'],
      ['✨', 'Covers with a glassy sheen', 'Every cover catches a little light now — a soft glass sheen across the top, the cover itself untouched.'],
      ['🍎', 'A real player on iPhone and iPad', 'Books now play through Apple’s own player: big TorBox / Real-Debrid files start faster and don’t stop to buffer, Easynews plays, the lock screen and headphones control it, and it keeps going with the screen off.'],
      ['🔎', 'Anna’s Archive and Mobilism on iPhone', 'The Book Hunt addon searches both on a server, so they work on iPhone and the web app too: add it in Settings → Addons.'],
      ['🚦', 'Fewer wasted requests', 'Ratings no longer keep asking Goodreads when it says no (it blocks shared servers): a book it refused waits 3 days, and Goodreads is paused for an hour after a few refusals. iTunes and Hardcover back off the same way, and their answers are kept on your device for hours. On the web app, ratings come from Audible.'],
      ['🧭', 'Book Hunt says what’s missing', 'When Mobilism answers but Anna’s Archive doesn’t (or the other way round), the reason shows under the results. Mobilism posts no longer offer Read — their files come through TorBox or Real-Debrid.'],
      ['📥', 'Offline downloads and Send to Kindle on iPhone', 'Download a book and listen without internet, as on Android — the files are in the Files app → On My iPhone → Audiohub → Audiohub downloads. And Send to Kindle e-mails books straight to your Kindle through your mail server (Settings → Send to Kindle).'],
      ['📦', 'Mobilism archives play on iPhone', 'A Mobilism post that comes as .zip or .rar (split parts too) is downloaded through Real-Debrid, unpacked on your iPhone and plays — as on Android. Newer RAR 5 archives work too.'],
      ['🛰️', 'Easynews without a VPN', 'Easynews blocked on your network? Settings → Usenet → “Easynews blocked on your network?”: paste the address of your own small Easynews relay (a free Cloudflare worker) and searches and books go through it.'],
      ['📰', 'Usenet', 'Settings → Usenet: sign in to Easynews (books play straight from it) and add your indexers — NZBgeek, NinjaCentral, Treasure Maps… (their NZBs go to your TorBox, then play). Results show on each book page; German books included.'],
      ['✉️', 'Send to Kindle from any e-mail', 'Not just Gmail: Outlook, iCloud, Yahoo, Fastmail and others are set up by themselves, or enter your own mail server (host, port, security). Gmail stays the default.'],
      ['🗑️', 'Delete a book', 'Press and hold a book → Delete…: it leaves Audiohub (your place, library, download). A book from a phone folder is hidden (the file stays — bring it back in Settings → Your files on this phone); a TorBox / Real-Debrid book can be deleted from your cloud too.'],
      ['🆕', 'Newest first', 'Your TorBox, Real-Debrid and phone rows (and their See all pages) start with the books added most recently — on the phone, by when the files arrived.'],
      ['🗂️', 'Your services on Home', 'TorBox, Real-Debrid, the books on your phone (and AllDebrid, Premiumize, Debrid-Link) each get their own row on Home, as Audiobookshelf does.'],
      ['📦', 'Source results in boxes', 'On a book page, each source (AudiobookBay, Knaben, Mobilism…) has its results in a box of its own, with its name and how many it found.'],
      ['📁', 'Your own files, easy to find', 'Library: the folder button beside search opens your files and folders on the phone (or lets you choose a folder). Also in Settings → Your files on this phone: add a folder or files, rescan, see what’s there.'],
      ['📱', 'Your own audiobooks on iPhone', 'Files app → On My iPhone → Audiohub: put audiobooks there (a folder per book), or tap Library → On this phone → Add folder / Add files. They play straight from the phone.'],
      ['🔌', 'AllDebrid, Premiumize, Debrid-Link', 'Connect them in Settings like TorBox and Real-Debrid: your cloud’s audiobooks show on Home, and Play from your sources fetches through whichever one you choose (Settings → Default debrid).'],
      ['🎙️', 'Hear the voice — authors too', 'On an author’s or narrator’s page: a sample of a book they read themselves (authors who read their own books too). “Where to start” sits beside it.'],
      ['⚙️', 'Search in Settings', 'Type “music”, “sleep” or “folders” at the top of Settings: only the matching settings show — and a way to things kept elsewhere, like your own audiobook files on the phone.'],
      ['♡', 'A heart on the book page', 'Next to 👍 / 👎: tap ♡ to keep the book in your library.'],
      ['🗂️', 'Edit a Found list', 'Library → Found → Edit: take single books off a list; the bin deletes just that list.'],
      ['👋', 'A quieter Home', 'A smaller greeting, without the “time left” line under it.'],
    ],
  },
  {
    id: '2026-11-17',
    title: 'A little motion',
    items: [
      ['🎀', 'Bookmark ribbon, chapter light, jump streak', 'A ribbon hangs on the cover near a bookmark; a gold light runs round the cover when a chapter ends; a streak runs along the bar when you jump far; another book fades in with its colours.'],
      ['✨', 'Quiet animations', 'The cover breathes while it plays, play turns into pause, a ripple on skip, the chapter name rises in, sparks on a like, a ring and tick for downloads, the cover grows into the player, and a moon rises for the sleep timer. Settings → Appearance → Motion: Off, Gentle or Full.'],
    ],
  },
  {
    id: '2026-11-15',
    title: 'Take a photo, start listening',
    items: [
      ['📚', 'A calmer Library', 'The book you’re on at the top with a play button, then a row for each shelf — In progress, Read later, Found, Audiobooks, Ebooks, Finished. See all opens the shelf with its filters. Notes, Tidy up, Stats and more are under ⋯.'],
      ['📖', 'Photo of a page → plays from there', 'Find books → Page: take the page of a paper book or an ebook. The audiobook plays from that page — point a finger at a line (or underline it) to start from that line.'],
      ['▶️', 'One book found? It plays', 'A cover or a barcode: the book plays by itself in 3 seconds — from your phone, Audiobookshelf, TorBox / Real-Debrid, or the best copy from your sources. Stop to just look, or switch it off on the Find books screen.'],
      ['🧑', 'Photos for authors and narrators', 'A missing photo is looked for in more places by itself. Tap the round photo on their page to pick another one, or use your own picture.'],
      ['🗂️', 'Found shelves', 'Lists you save from Find books are in Library → Found. And coming back from a book page keeps the list.'],
    ],
  },
  {
    id: '2026-11-14',
    title: 'A calmer player, smarter scenes, a tidier library',
    items: [
      ['📷', 'Find books in…', 'Discover → the camera: a photo of a cover, a barcode or a shelf, a screenshot, or a pasted link or list — the books in it, where you have each, Listen / Read, “I’m on page …”, and Read later / Library / Up next for many at once. Or Share → Audiohub+ from Chrome, Instagram and others.'],
      ['👤', 'Authors and narrators', 'Tap a name under By / Read by: a short bio, your books by them, their series, more of their books, a narrator’s voice — and Follow for “New from people you follow” on Home.'],
      ['🎯', 'Scenes land on the sentence', 'After jumping to a scene, the app listens a few seconds and moves to the scene’s own sentence (Settings → Playback to turn off). And back 5 s after a call, 30 s after a long break.'],
      ['🔒', 'Your own encrypted sync', 'Settings → Account: sync now runs on Audiohub’s own server, encrypted on your phone with your password — the server can’t read it, and it never pauses. Signed in to the old sync? Use “Move my data” once. Plus Export / Import a backup file.'],
      ['🎨', 'Player in the cover’s colours', 'The play button and controls take the cover’s colour; a line around the cover fills up through the chapter, with how many minutes are left in it.'],
      ['🌙', 'Night mode', 'At night the player turns dark and warm with bigger buttons, and dims itself after 20 seconds (tap to wake). Hours in Settings → Appearance.'],
      ['☾', 'You drifted off?', 'After the sleep timer stops a book: hear what happened in the last 10 minutes, or go back 10 minutes.'],
      ['⏭️', 'Credits skipped', 'Opening and end credits and the publisher’s intro are skipped when their chapter starts. Settings → Playback.'],
      ['🎯', 'Scenes found by reading', 'Play a scene: the AI reads the chapter in the ebook and finds where the moment starts — and the book plays from your place meanwhile. “Play …” always plays audio.'],
      ['🧠', '“Remember this” · “Where am I?”', 'Say “remember this” for a named bookmark with a line of what was happening (in Notes); “where am I?” tells you the chapter, how far, and what’s happening. In driving mode, tap the book for it.'],
      ['🚗', 'Driving mode by itself', 'Settings → Playback → pick your car’s audio: driving mode opens when it connects and closes when it goes. And a new driving mode layout.'],
      ['📚', 'Bookcase', 'Library → the new layout button: your books as spines in their covers’ colours. Finished ones lean.'],
      ['🪄', 'Tidy up', 'Library → the wand: the same book twice, missing covers, one author spelled two ways, books untouched for months, finished books still downloaded — each with a fix.'],
      ['🗓️', 'Your year in books', 'Stats → Your year: a picture of your hours, books finished, top author and favourite highlight, to share.'],
    ],
  },
  {
    id: '2026-11-08',
    title: 'Stats that add up, and your say on recommendations',
    items: [
      ['📊', 'Listening stats fixed', 'All time, Most listened and Top authors now include listening from before the stats began (as far as you’ve got into each book) — the same as the Library’s hours listened.'],
      ['⏳', 'When you’ll finish', 'A book’s page says when you started it and, from how you’ve been listening lately, about when you’ll finish.'],
      ['🙅', 'Already read it · Not for me', 'Press and hold any book: “Already read it” (just hides it) or “Not for me — fewer like this” (hides it and books like it). Undo in Settings → AI.'],
      ['🔇', 'Voice with AI: off', 'Settings → AI → Voice with AI off: no mic buttons and answers are never read aloud — text only.'],
      ['🔖', 'Read later', 'Press and hold a book → Read later. Your list is in Library → Read later; a book leaves it once you start it.'],
      ['📝', 'Import the books you’ve read', 'Settings → Books you’ve read → Paste list: one book a line from your notes, with stars or 4/5 if you rated it. They shape recommendations, are never suggested back, and show in Library → Finished. A Goodreads CSV import counts too.'],
      ['📖', 'Reading time counted properly', 'Page turns, taps, volume keys and reading along with the audiobook all count now.'],
      ['☁️', 'Send to Real-Debrid', 'Mobilism results now have Send to Real-Debrid too — for Rapidgator and other hosts TorBox doesn’t take. The book shows in Library → Your Real-Debrid and plays from there.'],
      ['🎨', 'Theme dice', 'The palette button on Home: one tap for a surprise theme (light or dark, colours that go together). Press and hold to go back to the one before.'],
      ['🗄️', 'Send to Audiobookshelf', 'Press and hold a TorBox / Real-Debrid book → Send to Audiobookshelf: only the books you choose go into your server (downloaded, uploaded into the folder set in Settings → Audiobookshelf → Send books to, then removed from the phone).'],
      ['🔎', 'Search in the car', 'Android Auto’s search and “Hey Google, play … on Audiohub” now look in your Audiobookshelf (works even with the app closed) and — with the app running in the background — your phone, cloud and sources too; the best match plays.'],
      ['▶️', 'Mobilism: Play', 'One Play button on Mobilism results: audio files play at once through Real-Debrid; archives (.zip / .rar, even split) are downloaded and unpacked on the phone, then play — and stay in Library → Downloaded.'],
      ['📚', 'Anna’s Archive', 'Settings → Addons → Anna’s Archive: ebooks searched in your in-app browser (pass the site’s check once with Open). With your membership’s secret key, Read and Save work in the app; without it, results open the site.'],
      ['🚫', 'Or AI off altogether', 'Settings → AI → AI features off: every AI button is hidden and nothing is sent to an AI. Recommendations, transcripts and reading aloud still work.'],
    ],
  },
  {
    id: '2026-11-07',
    title: 'Android Auto, and a better transcript',
    items: [
      ['🚗', 'Android Auto', 'In the car: Continue listening, Recently played, Downloaded and Now playing. Tap a book, say “Hey Google, play … on Audiohub”, or search — it plays from your place. With the app closed, downloaded books still play. (A phone-installed app: turn on Unknown sources in Android Auto’s developer settings.)'],
      ['📖', 'Transcript: the book’s own words', 'With the ebook attached, its words fill the gaps between matched lines and carry on past the last one — far fewer missing or misheard words. Heard lines start with a capital and end with a full stop. Tapping an ebook shows how far its download has got.'],
      ['📈', 'Top audiobooks and New audiobooks', 'Two new lists in Discover from Apple Books’ charts, each with See all.'],
      ['🎙️', 'Hide the Podcasts tab', 'Settings → Appearance → Podcasts tab.'],
      ['🎧', 'Mobilism works', 'Its audiobook topics are now recognised (the forum trail has a category in between), with Send to TorBox and Real-Debrid links on each result.'],
      ['🗣️', '“Hey Google, play … on Audiohub”', 'On the phone and in the car: plays the book of yours that matches, or opens the search with your words.'],
      ['📖', 'Text follows the audio', 'With the ebook attached, the transcript shows the book’s own paragraphs and lights the sentence being read, worked out from the audio’s time — it keeps up even when the ebook came late. Tap a sentence to play from there.'],
      ['⬇️', 'Ebook attach that works', 'Tapping a file now stops the background download and fetches yours fresh, with progress out of its size.'],
      ['🔁', 'Ink & Echo searches', 'Sources that forward the search to a new address are followed instead of failing.'],
      ['🌱', 'No more “seeds ?”', 'A result whose seed count isn’t known simply shows none.'],
    ],
  },
  {
    id: '2026-11-03',
    title: 'The right ebook, and a readable banner',
    items: [
      ['🎧', 'Mobilism Audiobooks (test)', 'Settings → Addons → Mobilism Audiobooks: Add, then Sign in once in the in-app browser. Book searches then include its Audiobooks forum — each topic checked to be in eBooks » Audiobooks — with Open topic and its download links. Your sign-in stays in the app.'],
      ['🔎', 'Play finds the book', 'Authors written with degrees (“Brené Brown PhD LMSW”) no longer make the real book look like another one.'],
      ['📖', 'The real book for the transcript', 'The ebook found for the transcript is the book itself — its title first — not a summary, study guide or “30 minute expert” companion. Among real matches, an EPUB, the smaller file first. Choose shows the list and attaches nothing until you tap one; the automatic search is lighter (no PDFs, one at a time).'],
      ['🌓', 'Banner without a cover', 'A cloud book with no cover gets a title tile on Home, and its text stays readable in light themes (it was white on a pale background).'],
      ['🧹', 'Bookracy gone', 'The Bookracy site is gone, so its search is removed — ebook searches no longer wait on it.'],
    ],
  },
  {
    id: '2026-11-02',
    title: 'Libby, the phone copy first, and your own covers',
    items: [
      ['📚', 'Libby', 'Settings → Libby: add your library cards (card number + PIN). Book pages and search show copies at your libraries — Borrow, Place hold, Listen in Libby — and Library has a Libby tab with your loans, holds ready to borrow and holds (Renew, Return, Cancel hold).'],
      ['📱', 'Plays the copy on your phone first', 'Resume a book (Continue, the mini player, Library) and it plays the copy in your phone folders when there is one — offline, no buffering, same place. Tapping a TorBox or Audiobookshelf copy on the book page still plays that copy.'],
      ['🖼️', 'Your own cover pictures', 'Press and hold a book → Find a better cover & details → Or choose your own picture from the phone. A cover you choose (yours or one you picked) now stays — it was swapped back for Audible’s — and shows in the player and on Home too.'],
      ['⚡', 'Server slow? TorBox at once', 'When Audiobookshelf is slow, a copy that’s ready in TorBox / Real-Debrid starts within seconds, at your place (by the parts’ file sizes when their lengths aren’t known yet).'],
      ['🅼', 'MyAnonamouse stays signed in', 'Settings → Tracker: paste your mam_id session once; the app keeps it fresh when your network changes, so no more “ASN mismatch” logouts.'],
      ['⭐', 'Ratings on more books', 'Audible’s stars show when Goodreads doesn’t have the book.'],
      ['🌓', 'Easier to read', 'Menus are readable in light themes, the reader’s voice list on dark pages, the read-aloud bar is slim again, switches in Settings are normal size and no stray “0” under cards.'],
      ['🎯', 'Real book first', 'In Audible search, unrated copycats of a book (“12 Rules for Life In English”) go below the real one.'],
      ['📖', 'Ebook for the transcript, faster', 'Only ebook sources are searched, and the first clear EPUB is attached straight away.'],
    ],
  },
  {
    id: '2026-10-31',
    title: 'Ivory & Gold, and fixes from your notes',
    items: [
      ['🅼', 'M in the background', 'MyAnonamouse: tap M and the app finds the book itself — freeleech or VIP first, then M4B / MP3 (or EPUB for ebooks) and the most seeders — downloads it (trying again if the first download fails) and sends it to qBittorrent. Nothing opens. Press and hold M to see the search instead. Settings → Tracker: turn it off, or let it spend a freeleech wedge when the copy isn’t free.'],
      ['🕘', 'Playback history', 'Player → More → History: every play, pause, skip, jump, chapter change and sleep-timer stop, with the time and where you were, grouped by listening session. Fell asleep or bumped skip? Tap the entry to go back.'],
      ['🔄', 'Audiobookshelf in step', 'A book starts from the newer place — your server’s (another app went further) or this phone’s — and progress goes through the server’s own session, so the percentage and listening time update there too.'],
      ['🛟', 'Server down? Still plays', 'When your Audiobookshelf isn’t answering, Play uses your copy on the phone, downloaded or in TorBox / Real-Debrid, from the same place.'],
      ['🎯', 'The right book', '“The Greatest Secret” is no longer offered for “The Secret”, nor other books of a series (Red Rising) — they wait under loose matches.'],
      ['📖', 'Text view ebook', 'While it looks for the ebook: Choose or Stop. It gives up after a minute, and the ebook sheet always closes.'],
      ['🧩', 'Add-on torrents play', 'Add-ons that offer a torrent instead of a link now play through TorBox / Real-Debrid.'],
      ['🧩', 'Sources are add-ons now', 'No more sources built into the app: AudiobookBay, Knaben and Ink & Echo are ordinary add-ons in Settings → Addons, under their own names — remove any that stop working. Bookracy (shut down) is gone; the others can be added back with one tap there.'],
      ['🌱', 'AudiobookBay seeds', 'Results no longer all show 0 seeds: when the site doesn’t say, it reads “seeds ?” and the real count is fetched from TorBox where it can be.'],
      ['⏪', 'Highlights start earlier', 'Tapping a highlight or bookmark plays from 30 seconds before it, so you hear the lead-in.'],
      ['📚', 'Kindle for torrent ebooks', 'Torrent ebook results have a Kindle button next to Read and Save: it fetches the EPUB (or PDF) and sends it to Kindle or another app.'],
      ['🔎', 'One tracker button', 'The FL / VIP and All buttons are now one letter button: tap searches with your filter, press and hold searches everything.'],
      ['🏠', 'No double sends', 'On a book from your Audiobookshelf, playing it through TorBox no longer sends it home to qBittorrent again; ♥ says “Added to your library” and Offline is now “Download · plays without internet”.'],
      ['⏱️', 'Listen for 10 / 30 / 60 minutes', 'Home → Listen for…: 10 minutes plays a few of your saved passages from different books, 30 your current book, 60 your current book and then your next one. It stops by itself on time — no streaks, no reminders. (Customise Home can hide it.)'],
      ['📑', 'Chapter summaries', 'Player → chapter list: chapters you’ve reached have a Summary — a few points and the key idea, from the book’s own text when its ebook is attached. Kept, so the next time it opens at once. No spoilers: later chapters don’t offer one.'],
      ['⏭️', 'Up next', 'Line up what to listen to next: press and hold a book → Add to Up next (or hold a bookmark to queue that passage). It shows on Home and in the player (More → Up next), and the next one starts when a book ends — each from its own place.'],
      ['📊', 'Reading stats', 'Library → Stats now has Listening and Reading: time spent reading ebooks today, this week and in all, your reading streak, when you read, your most-read books and the ebooks you finished. Counted while the reader is open and in use, or reading aloud.'],
      ['🖼️', 'Find a cover from more places', 'Press and hold a book → Find cover & details, or on the book page: it now searches Audible, Apple audiobooks, Apple Books, Goodreads, Google Books and Open Library at once. Missing covers are also looked up in Apple Books and Goodreads by themselves.'],
      ['🔁', 'Follows Absorb', 'Listened further in Absorb (or any Audiobookshelf app)? Audiohub carries on from there — when you open the book and when you press play after a break, even if you play it here from TorBox or a download. And your place here is written back to your server, so the other app follows too.'],
      ['🖼️', 'Square audiobook covers', 'Books with a tall print cover now show their square audiobook cover from Apple Books (or Audible) when there is one — on Home, in the player and everywhere else — instead of a cut-off one.'],
      ['▶️', 'New player', 'The cover in the middle, where it plays from on top, chapter and X-Ray as pills, an Ask · Explain · Find · X-Ray row, and Speed · Sleep · Text · Voice · Mark · More with labels. Challenge, Rabbit hole, Related, Recall and Remember are under More.'],
      ['💬', 'Ask AI, redone', 'Answers on a clean card in a book font, with where they came from (your ebook, what you’ve heard, or what the AI knows), Share / Copy / Listen / Save, and follow-up questions. Voice and spoiler settings sit under ⚙.'],
      ['🎧', 'Read along with the audio', 'Open the ebook while its audiobook plays and tap “Follow the audio”: the paragraph being read lights up and stays on screen (scroll yourself and it waits a few seconds). Works with any edition — it listens for the words.'],
      ['🧭', 'Text stays in step', 'The Text view no longer jumps to another page when the book repeats a phrase (“the law of attraction…”): lines keep to the book’s order and a far jump needs much stronger proof.'],
      ['🤍', 'Ivory & Gold', 'A new light look: warm ivory, ink text and an antique-gold accent (Settings → Appearance has the others).'],
      ['📜', 'Text, full screen', 'Tap Text in the player: the words fill the screen like a page, the line being read is lit, and a slim strip keeps play, skip, speed and where you are.'],
      ['🖼️', 'Whole covers', 'Tall covers are no longer cropped to squares: the whole cover shows on a soft blur of itself, and covers load sharper.'],
      ['✋', 'Press and hold a book', 'Hold any cover for Play, Download, library, tag, Mark as finished, Reset progress, Details and Remove from Continue listening.'],
      ['🏠', 'Tighter Home', 'Rows sit closer together, with how many books each source or shelf has next to its name.'],
      ['🎨', 'New icons and greeting', 'AI buttons use a chat bubble instead of the little stars, “Recommended” rows a compass, Podcasts a broadcast icon; the greeting is one line in one font (“Good evening, name”) with the date under it.'],
      ['📖', 'Ask AI reads your ebook', 'With the ebook attached (or the book open in the reader), Ask AI answers from the book’s own text — the passages that fit your question, never past where you are with No spoilers on. No ebook: it uses what you’ve heard so far (live transcript).'],
      ['🎙️', 'Voice: play means play', '“Play <book>” plays it even with another book loaded, titles with “where / when” in them work, and questions always go to Ask AI. A book you don’t have yet plays from your sources — instant in TorBox first, then the most seeds.'],
      ['🛠️', 'Issues & support', 'Settings → Issues & support: known issues on GitHub, suggest a feature, detailed logging for hard-to-catch problems, and the problem report.'],
      ['✨', 'Smaller fixes', 'Chapter pill shows the chapter’s own title (Chapter 6 · 8/10); listening options come before ebooks on the book page; ebook files that don’t open aren’t offered again; Kindle addresses can’t be wiped by sync; button labels stay inside.'],
    ],
  },
  {
    id: '2026-10-29',
    title: 'Names heard right',
    items: [
      ['📑', 'Chapters in one-file audiobooks', 'Books that come as a single file now show their chapters more often: read from inside M4B and MP3 files (both kinds of chapter marks), or else the book’s published chapter list, fitted to your copy (shown with ≈).'],
      ['🎯', 'Fewer wrong books', 'For a short title like “Civilization”, Your copies and Sources no longer show other books with that word in their name — the author has to match too (the rest wait under “loose matches”).'],
      ['📖', 'More ebooks for the Text view', 'Ebooks whose source doesn’t say the file type (Ink & Echo) can now be attached too — the app checks the file and uses it if it’s an EPUB or PDF. Or choose any ebook file on your phone (e.g. in Downloads).'],
      ['💾', 'Save any ebook', 'Every ebook result now has Save. MOBI and others go to your phone’s Downloads; a file of unknown type is checked first — if it’s really an EPUB or PDF, Read opens it in the app. MOBI / AZW3 results are tucked behind a button (the app can’t read them).'],
      ['🔎', 'Search for the right ebook', 'Text view → Change (or Get the ebook) now has a search box: type “harry potter chamber of secrets” when the audiobook is just called “Harry Potter”.'],
      ['🗣️', 'Snape, not snake', 'The Text view puts misheard character names right (“snake” → Snape, “hogwards” → Hogwarts), using X-Ray’s cast and the ebook when it’s attached — a real snake in the book stays a snake.'],
    ],
  },
  {
    id: '2026-10-28',
    title: 'Select by sliding, and fixes',
    items: [
      ['👆', 'Press, hold and slide', 'In ebooks, press on a word, hold a moment, then slide your finger — the selection follows it, word by word (the page scrolls at the edges). Lift, then Highlight.'],
      ['⏩', 'Reading speed', 'While a book is read aloud, tap the 1× button on the bar for faster or slower (up to 2×) — it changes at once.'],
      ['💬', 'Nicer quote sharing', 'Pick the look (Paper, Cover colours, Night) with a preview; text set like a book page. The message is just the book and a short “Open in Audiohub” link — and a long note goes in full as text, or share it all as text.'],
      ['📖', 'The ebook follows the audiobook', 'An ebook attached to an audiobook now works for every copy of it — another source, a download — so the Text view shows the book’s real words, not misheard ones.'],
    ],
  },
  {
    id: '2026-10-27',
    title: 'Share what you love',
    items: [
      ['💬', 'Share a quote', 'In Notes, tap Share on a highlight, transcript quote or bookmark: a quote card with a link goes to WhatsApp, Telegram, anywhere.'],
      ['🔗', 'Open shared quotes', 'Tap a shared link to read it — or open it in Audiohub to play from that exact moment (or the passage in the ebook).'],
      ['⬇️', 'Don’t have the book?', 'Get it first; when you play it, the app offers “Jump to the shared quote”.'],
      ['🖍️', 'Highlights stay put', 'Highlights and notes are now also saved in the app’s own files, so a full phone storage can’t lose them — and they’re in backups and sync. They show however you open the book (source, Downloads, another copy).'],
      ['✂️', 'Easier highlighting', 'Long-press a word, then tap Sentence, Paragraph or + Next to select exactly that — no fiddly dragging. The page no longer jumps while you select, and the buttons stay at the bottom.'],
      ['🌐', 'Translate into your language', 'Translate now works in Hindi, Bengali, Marathi, Tamil, Telugu, Gujarati, Urdu, Spanish, French and more — and 🔊 reads the translation in a natural voice for that language.'],
      ['📖', 'Read a whole book in Hindi', 'In the reader, Text (T) → “Read this book in…”: pages are translated as you read (and kept), and Read aloud speaks them in a natural Hindi (or other) voice.'],
      ['📝', 'This book’s notes, right there', 'In the reader, tap ✎ at the top; in the player, More → Notes. Highlights, notes and bookmarks of that book — from its ebook and its audiobook — to jump to, edit or share.'],
    ],
  },
  {
    id: '2026-10-26',
    title: 'Tags, highlights and Send to Kindle',
    items: [
      ['🏷️', 'Your own tags', 'Add tags like Psychology or Science on any book page, then filter by them in Library → Audiobooks / Ebooks.'],
      ['✍️', 'Highlight what you hear', 'In the player’s Text view, long-press a line to highlight it. It shows up in Notes as a quote — tap it to play from that moment.'],
      ['📚', 'Send to Kindle, directly', 'Add your Kindles and a Gmail app password in Settings → Send to Kindle: Kindle buttons then e-mail the book straight to the Kindle. Several Kindles? You pick one, or all.'],
      ['👋', 'Greeting', 'Type “.” as your name in Settings to be greeted without one.'],
    ],
  },
  {
    id: '2026-10-25',
    title: 'A fresh look and better sources',
    items: [
      ['🎨', 'New look', 'A cleaner font, polished covers (books without one get a printed-jacket cover) and six new light themes: Linen, Cloud, Apricot, Sage, Lilac, Stone & Brass.'],
      ['🔎', 'Sources, tidied', 'Audiobooks first, then ebooks, three of each with “Show more”; readable titles and format badges. Ebook results always say Read, never Play.'],
      ['⚡', 'Fewer hangs', '“Getting the file list” now stops at once with the reason, and problem reports include what TorBox said.'],
    ],
  },
];

const seen = persisted('changesSeen', '');
export const changesSeen = seen;

/** The update box: shown once for the newest entry the app hasn't shown yet. */
export function WhatsNew() {
  const last = useStore(seen);
  const [forced, setForced] = useState(null);
  showWhatsNew = () => setForced(CHANGES[0].id);
  // A brand-new install has nothing to catch up on: remember this version quietly.
  // (Someone updating from before this box existed has books or progress: show the newest.)
  const newInstall = !last && !Object.keys(library.get()).length && !Object.keys(progress.get()).length;
  useEffect(() => {
    if (newInstall) seen.set(CHANGES[0].id);
  }, [newInstall]);
  if (newInstall && !forced) return null;
  const fresh = forced ? CHANGES.slice(0, 2) : last ? CHANGES.filter((c) => c.id > last) : CHANGES.slice(0, 1);
  if (!fresh.length) return null;
  const close = () => {
    seen.set(CHANGES[0].id);
    setForced(null);
  };
  return (
    <div class="sheet-backdrop" onClick={close}>
      <div class="sheet whats-new" onClick={(e) => e.stopPropagation()}>
        <div class="sheet-handle" />
        <small class="wn-kicker">What’s new</small>
        {fresh.map((c) => (
          <section>
            <h3>{c.title}</h3>
            <ul>
              {c.items.map(([icon, head, text]) => (
                <li>
                  <span class="wn-icon">{icon}</span>
                  <span>
                    <b>{head}</b>
                    <small>{text}</small>
                  </span>
                </li>
              ))}
            </ul>
          </section>
        ))}
        <button class="btn primary wide" onClick={close}>
          Got it
        </button>
      </div>
    </div>
  );
}

/** Open the box again (Settings → What's new). */
export let showWhatsNew = () => {};
