// Audibrisk's shell: one screen (Home: search, Continue listening, your library), a book page,
// the player and a quiet settings sheet. No tabs.
import { useEffect, useState } from 'preact/hooks';
import { App as CapApp } from '@capacitor/app';
import { Capacitor } from '@capacitor/core';
import { nav } from '../src/lib/nav.js';
import { Toaster, Guard } from '../src/components/common.jsx';
import * as player from '../src/lib/player.js';
import { Home, BookPage, PeoplePage } from './screens.jsx';
import { MiniPlayer, FullPlayer } from './player.jsx';
import './update.js';
import { useStore } from '../src/lib/store.js';
import { useBackClose } from '../src/lib/nav.js';
import { powerNow, askPower, notNow } from './power.js';
import { Tour } from './tour.jsx';

const ROUTES = { book: BookPage, people: PeoplePage };

export function App() {
  const [route, setRoute] = useState(nav.state());
  const [hasBook, setHasBook] = useState(!!player.getState().book);
  useEffect(() => nav.subscribe(setRoute), []);
  useEffect(() => player.subscribe((s) => setHasBook(!!s.book)), []);
  // Scrolled down: a soft fade under the clock and battery, so the page doesn't run under them.
  const [scrolled, setScrolled] = useState(false);
  useEffect(() => {
    const on = () => setScrolled(window.scrollY > 6);
    window.addEventListener('scroll', on, { passive: true });
    return () => window.removeEventListener('scroll', on);
  }, []);
  useEffect(() => {
    if (!Capacitor.isNativePlatform()) return;
    const h = CapApp.addListener('backButton', () => {
      if (!nav.back()) CapApp.minimizeApp();
    });
    return () => h.then((x) => x.remove());
  }, []);
  const top = route.top;
  const Screen = top ? ROUTES[top.name] : Home;
  return (
    <div class={'b-app' + (hasBook ? ' b-has-player' : '')}>
      <i class={'b-topfade' + (scrolled ? ' on' : '')} aria-hidden="true" />
      <main class="b-page" key={top?.key || 'home'}>
        <Guard key={top?.key || 'home'}>{Screen && <Screen {...(top?.params || {})} />}</Guard>
      </main>
      {hasBook && route.overlay !== 'player' && <MiniPlayer />}
      {route.overlay === 'player' && <FullPlayer />}
      <KeepPlaying />
      <Tour />
      <Toaster />
    </div>
  );
}

// Asked once, the first time a streamed book plays (Android, battery still "Optimized"): with
// it, Android keeps the book playing with the screen off. Settings → Playback changes it later.
function KeepPlaying() {
  const { offer } = useStore(powerNow);
  if (!offer) return null;
  return <KeepPlayingSheet />;
}

function KeepPlayingSheet() {
  useBackClose(true, notNow);
  return (
    <div class="b-sheet-bg" onClick={notNow}>
      <div class="b-sheet" onClick={(e) => e.stopPropagation()}>
        <h3>Keep playing with the screen off?</h3>
        <p class="b-sheet-sub">Android can put Audibrisk to sleep a few minutes after the screen goes off, and your book stops. Let it run in the background and the book plays on — it only works while you listen.</p>
        <p class="b-sheet-sub">You can change this any time in Settings.</p>
        <div class="b-upnext-actions">
          <button class="b-pill" onClick={notNow}>
            Not now
          </button>
          <button class="b-pill b-pill-go" onClick={askPower}>
            Allow
          </button>
        </div>
      </div>
    </div>
  );
}
