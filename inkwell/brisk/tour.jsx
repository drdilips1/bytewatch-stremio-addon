// A short tour the first time Audibrisk opens (fresh installs only): four cards, Skip any time.
// Settings → About → "Show the tour" plays it again.
import { useState } from 'preact/hooks';
import { Icon } from '../src/components/icons.jsx';
import { persisted, useStore } from '../src/lib/store.js';
import { useBackClose } from '../src/lib/nav.js';

// Existing listeners never see it (no key = seen); main.jsx sets false on a fresh install.
export const tourSeen = persisted('briskTourSeen', true);

const STEPS = [
  { icon: 'search', title: 'Search, tap, listen', text: 'Type a book, an author or a narrator. Tap a book and it plays — no menus, no downloads to wait for.' },
  { icon: 'bolt', title: 'Bring your debrid', text: 'Connect TorBox, Real-Debrid, AllDebrid or Premiumize once in Settings. Books marked ⚡ Instant are already on your service and start in seconds. Free LibriVox classics play without one.' },
  { icon: 'library', title: 'Your shelf, kept for you', text: 'Continue Listening picks up at the same second. Books in your cloud show up in Your library by themselves, and Ready to play now finds popular non-fiction that starts at once. Press and hold any cover for its page, a better cover or Want to listen.' },
  { icon: 'moon', title: 'A player that stays out of the way', text: 'Sleep timer, speed, chapters, bookmarks and Skip intro & credits are in the player. It keeps playing with the screen off — on Android it asks once, the first time.' },
];

export function Tour() {
  const seen = useStore(tourSeen);
  if (seen) return null;
  return <TourCards />;
}

function TourCards() {
  const [i, setI] = useState(0);
  const done = () => tourSeen.set(true);
  useBackClose(true, () => (i > 0 ? setI(i - 1) : done()));
  const s = STEPS[i];
  const last = i === STEPS.length - 1;
  return (
    <div class="b-tour" role="dialog" aria-label="Welcome to Audibrisk">
      <button class="b-tour-skip" onClick={done}>
        Skip
      </button>
      <div class="b-tour-card" key={i}>
        <span class="b-tour-icon">
          <Icon name={s.icon} size={34} />
        </span>
        {i === 0 && <p class="b-tour-kicker">Welcome to Audibrisk</p>}
        <h2>{s.title}</h2>
        <p>{s.text}</p>
      </div>
      <div class="b-tour-foot">
        <div class="b-tour-dots" aria-hidden="true">
          {STEPS.map((_, n) => (
            <i class={n === i ? 'on' : ''} />
          ))}
        </div>
        <button class="b-pill b-pill-go" onClick={() => (last ? done() : setI(i + 1))}>
          {last ? 'Start listening' : 'Next'}
        </button>
      </div>
    </div>
  );
}
