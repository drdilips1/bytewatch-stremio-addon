# Narrato feature plan (agreed in batches, 22 Dec 2026)

Rules kept: build only on "Build"; one build a day; no voice-recipe changes (voice lock); any change that can touch
battery is compared with 1.9.28/1.9.32 (≈12%/h live, ≈3%/h prepared); no piracy sources (public domain only).

## Batch 1 – quick wins (Android 1.9.33 code 43 + iPhone 1.0.x)
1. R8 code shrinking for lite (Play "DEX optimization" warning, deadline Feb 2027). Keep rules for sherpa-onnx JNI,
   the WebView bridge (@JavascriptInterface) and Kotlin reflection; test every screen before upload.
2. "Rate Narrato": Play In-App Review / StoreKit requestReview, once, after ~30 min of listening in total; never again
   after it is shown (the stores also cap it).
3. Fix whatever the 11 iPhone testers report (crash log pending).
Test: internal testing / TestFlight, 1 h battery check, then production.

## Batch 2 – the free library (both apps)
4. "Free books" tab: public-domain classics from Project Gutenberg / Standard Ebooks (EPUB), curated list of ~50
   (classics, Sherlock Holmes, Austen, Dickens…), search by title/author, one-tap download into the library.
   Privacy policy: add the book source (only the chosen book is downloaded).
Test: download, open, play; offline after download.

## Batch 3 – sharing (both apps)
5. "Share as audio clip": select up to ~30 s of text → audio in the current voice + a card image with the text and
   "Made with Narrato" + store link → share sheet (WhatsApp, Instagram). Made on the phone, nothing uploaded.
6. Home-screen widget "Continue listening" (Android widget, iOS WidgetKit).

## Batch 4 – study and listening on the go
7. Study tools: repeat paragraph / A–B loop, speed per book, "read only my highlights".
8. Android Auto + CarPlay playback controls (CarPlay needs Apple's audio-app entitlement request).
9. iPhone: camera / photo page scan (Vision OCR, on device). Android already reads photos.

## Batch 5 – iPhone parity and battery
10. Tonight's list on iPhone (BGProcessingTask, external power, cool, battery ≥ 60%).
11. Export a chapter as an audio file (m4a), possibly premium later.

## Later (needs the user's decision)
- More languages (e.g. Hindi): only voices the user has listened to and approved.
- Subscription with a 7-day trial (Paid Apps agreement, Play payments profile).
