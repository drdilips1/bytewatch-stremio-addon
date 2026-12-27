// Private OceanofPDF catalogue (personal builds only): the search button and the imported
// results, shown under Discover's search and in Library → Ebooks.
import { useStore } from '../lib/store.js';
import { toast } from './common.jsx';
import { logError } from '../lib/report.js';
import { oceanHits, oceanAll, oceanBusy, listenOcean, searchOcean, openOceanBook, oceanMatches, mainOceanTitle, oceanFileBook, oceanSaved, oceanKey, oceanFormatsOf, quietSearch, oceanQuiet, oceanSearched, oceanStep, quietSearchNow, quietSearchAlso, surnameOf, startOceanBook, submitOceanCode, cancelOceanBook } from '../lib/oceanpdf.js';
import { useEffect, useRef, useState } from 'preact/hooks';
import { Icon } from './icons.jsx';
import { savedEbooks } from '../lib/epub.js';
import { nav } from '../lib/nav.js';

listenOcean(
  (n) => toast(n ? `Imported ${n} OceanofPDF result${n === 1 ? '' : 's'}` : 'No OceanofPDF results imported'),
  async (e) => {
    try {
      const { directReaderBook, loadCloudEbook } = await import('../lib/epub.js');
      const book = oceanFileBook(e, directReaderBook);
      if (!book) return toast('That download isn\u2019t an EPUB or PDF');
      await loadCloudEbook(book); // kept: Library → Ebooks → Downloaded
      if (e.key) oceanSaved.set((all) => ({ ...Object.fromEntries(Object.entries(all).slice(-299)), [e.key]: book }));
      if (e.mode === 'save') toast('Saved — Library → Ebooks → Downloaded');
      else nav.push('reader', { book });
    } catch (err) {
      toast(err?.message || 'Couldn\u2019t open the downloaded book');
    }
  },
);

export function OceanResults({ term }) {
  const { items, query } = useStore(oceanHits);
  const busy = !!useStore(oceanBusy).query || !!useStore(oceanQuiet).q;
  const t = String(term || '').trim();
  const start = () => (t.length < 2 ? toast('Enter at least two characters to search OceanofPDF') : quietSearchNow(t));
  // Searched by itself like the other sources (it needed a tap): the term you stop typing on.
  useEffect(() => {
    if (t.length >= 2) quietSearch(t);
  }, [t.toLowerCase()]);
  // The results shown belong to this search (or, with no search, the last one).
  const shown = !t || query.toLowerCase() === t.toLowerCase() ? items : [];
  return (
    <section class="ocean-results">
      <h3 class="section-label pad">Your OceanofPDF catalogue</h3>
      <div class="pad">
        <button class="pill small" disabled={busy || t.length < 2} onClick={start}>
          {busy ? <span class="spinner small" /> : 'Search again'}
        </button>
        <small class="muted"> Private to this phone. Results appear here by themselves.</small>
      </div>
      {shown.length > 0 && (
        <>
          <p class="muted pad-s">
            Results for “{query}” · {shown.length}
          </p>
          <div class="src-list">{shown.slice(0, 12).flatMap((item) => oceanFormatsOf(item).map((f) => <SourceLikeRow key={item.id + f} item={item} format={f} />))}</div>
        </>
      )}
    </section>
  );
}

/** One format of one result, like any other source's ebook row: Read and Save. */
function SourceLikeRow({ item, format }) {
  const savedMap = useStore(oceanSaved);
  const kept = useStore(savedEbooks);
  const book = savedMap[oceanKey(item, format)];
  const have = !!(book && kept[book.uid]);
  const key = oceanKey(item, format);
  const step = useStore(oceanStep);
  const mine = step.key === key ? step : null;
  const fallback = (mode) => openOceanBook(item, { format, mode }).catch((e) => toast(e?.message || 'Could not open OceanofPDF'));
  const go = (mode) => {
    if (have && mode === 'read') return nav.push('reader', { book });
    startOceanBook(item, format, mode).catch(() => fallback(mode));
  };
  // The hidden page didn't go as expected: the site's page in a sheet instead.
  // Never stuck: no word from the hidden page for 20 s (it sends one every 5 s) counts as failed.
  useEffect(() => {
    if (!mine || mine.stage === 'failed' || mine.stage === 'code') return;
    const t = setTimeout(() => {
      const cur = oceanStep.get();
      if (cur.key === key && cur.seen === mine.seen) {
        cancelOceanBook();
        oceanStep.set({ ...cur, key, stage: 'failed', why: cur.stage === 'pressing' && !cur.page ? 'no word from the hidden page' : 'stopped at: ' + cur.stage });
      }
    }, mine.stage === 'getting' ? 240000 : 20000); // the download itself can take a while
    return () => clearTimeout(t);
  }, [mine?.seen, mine?.stage]);
  // Waiting for the site's code: the hidden page keeps saying it's there, so it was never counted
  // as stuck (owner: "stuck at waiting for code"). 25 s with no code box: the site's page instead.
  useEffect(() => {
    if (mine?.stage !== 'pressed') return;
    const left = 25000 - (Date.now() - (mine.since || Date.now()));
    const t = setTimeout(() => {
      const cur = oceanStep.get();
      if (cur.key === key && cur.stage === 'pressed') {
        cancelOceanBook();
        oceanStep.set({ ...cur, key, stage: 'failed', why: 'no-code' });
      }
    }, Math.max(0, left));
    return () => clearTimeout(t);
  }, [mine?.stage, mine?.since]);
  useEffect(() => {
    if (mine?.stage === 'failed') {
      logError('OceanofPDF', `${mine.why || 'failed'} — page: ${mine.page || '?'} (${mine.at || '?'})`);
      oceanStep.set({ key: '' });
      toast(`Opening OceanofPDF\u2019s page instead (${{ check: 'the site wants a quick check', 'no-button': 'no EPUB/PDF button found', 'no-code': 'no code box found', timeout: 'took too long' }[mine.why] || mine.why || 'didn\u2019t work'})`);
      fallback(mine.mode || 'read');
    }
  }, [mine?.stage]);
  return (
    <div class="src-row is-ebook">
      <div class="src-top">
        {item.cover ? <img class="src-cover" src={item.cover} alt="" loading="lazy" referrerpolicy="no-referrer" onError={(e) => (e.currentTarget.style.visibility = 'hidden')} /> : <span class="src-fmt">{format}</span>}
        <div class="src-names">
          <div class="src-title">{item.title}</div>
          {item.author && <div class="src-sub">{item.author}</div>}
          <div class="src-meta">
            <span>{format}</span>
            <span>OceanofPDF</span>
            {have && <span class="ocean-saved">Saved</span>}
          </div>
        </div>
      </div>
      <div class="src-actions ready">
        <button class="btn primary" onClick={() => go('read')}>
          <Icon name="book" size={16} /> Read
        </button>
        <button class="btn secondary play-alt" disabled={have} onClick={() => go('save')} aria-label="Save to this phone">
          <Icon name={have ? 'check' : 'download'} size={14} /> {have ? 'Saved' : 'Save'}
        </button>
      </div>
      {mine ? <OceanCode step={mine} format={format} onPage={() => (cancelOceanBook(), fallback(mine.mode || 'read'))} /> : !have && <p class="muted ocean-note">Asks for a short code from the site — then it opens here.</p>}
    </div>
  );
}

/** Under a row: the steps, and the site's code box (you type the code; it goes back to the site). */
function OceanCode({ step, format, onPage }) {
  const [code, setCode] = useState('');
  const [sending, setSending] = useState(false);
  const box = useRef(null);
  useEffect(() => setSending(false), [step.stage, step.text, step.note]);
  useEffect(() => {
    if (step.ready) box.current?.focus();
  }, [step.ready, step.stage]);
  useEffect(() => {
    if (step.wrong) setCode('');
  }, [step.wrong, step.text]);
  const send = (e) => {
    e?.preventDefault();
    if (!code.trim()) return;
    setSending(true);
    submitOceanCode(code).catch(() => toast('That page has closed — tap Read again'));
  };
  if (step.stage !== 'code')
    return (
      <div class="ocean-step">
        <span class="spinner small" /> {step.stage === 'getting' ? 'Getting the book…' : step.stage === 'pressed' ? 'Waiting for the site\u2019s code…' : `Getting the ${format} ready…`}
        {step.stage !== 'getting' && (
          <button class="link" onClick={onPage}>
            Open page
          </button>
        )}
        <button class="link" onClick={cancelOceanBook}>Cancel</button>
      </div>
    );
  return (
    <form class="ocean-code" onSubmit={send}>
      {step.text && <p class="ocean-code-text">{step.text}</p>}
      {step.imgs?.map((src) => <img key={src} src={src} alt="Code" referrerpolicy="no-referrer" />)}
      {step.wrong && <p class="ocean-code-warn">That code wasn’t right — try again.</p>}
      {step.note === 'wait' && <p class="ocean-code-warn">The site’s timer hasn’t finished — try again in a moment.</p>}
      <div class="ocean-code-row">
        <input ref={box} value={code} onInput={(e) => setCode(e.currentTarget.value)} placeholder={step.ready ? 'Code' : 'Wait for the timer…'} disabled={!step.ready} autocomplete="off" autocapitalize="characters" spellcheck={false} maxLength={20} autoFocus />
        <button class="btn primary" disabled={sending || !step.ready || !code.trim()}>
          {sending ? <span class="spinner small" /> : 'Submit'}
        </button>
        <button type="button" class="link" onClick={cancelOceanBook}>Cancel</button>
      </div>
    </form>
  );
}

/** In a book's sources: its OceanofPDF copies (found by a hidden search, once a day), as EPUB / PDF rows. */
export function OceanInSources({ title, author }) {
  const all = useStore(oceanAll).items;
  const busy = !!useStore(oceanBusy).query;
  const q = mainOceanTitle(title);
  // With the author's surname: a short title alone ("Range") brings back too many other books.
  const last = surnameOf(author);
  const sq = last && !q.toLowerCase().includes(last) ? `${q} ${last}` : q;
  const k = sq.toLowerCase();
  const quiet = useStore(oceanQuiet).q === k;
  const st = useStore(oceanSearched)[k];
  useEffect(() => {
    if (q.length >= 2) quietSearch(sq);
  }, [k]);
  // Only this book's copies (not everything else the search found).
  const hits = oceanMatches(title, author, all).slice(0, 6);
  // Title + surname found nothing (some searches look at titles only): the title alone too.
  useEffect(() => {
    if (q.length >= 2 && st?.ok && !hits.length && sq !== q) quietSearchAlso(q);
  }, [st?.ok, hits.length, k]);
  if (q.length < 2) return null;
  const check = () => searchOcean(sq).catch((e) => toast(e?.message || 'Could not open OceanofPDF'));
  if (!hits.length && !quiet && !st?.check) return null; // nothing there: nothing shown
  return (
    <div class="src-sec src-ocean">
      <div class="src-sec-head">
        <b>OceanofPDF</b>
        {hits.length > 0 && <small>{hits.reduce((n, h) => n + oceanFormatsOf(h).length, 0)}</small>}
      </div>
      {quiet && !hits.length && (
        <p class="muted pad-s">
          <span class="spinner small" /> Checking OceanofPDF…
        </p>
      )}
      {st?.check && !hits.length && (
        <button class="btn ghost-wide" disabled={busy} onClick={check}>
          {busy ? <span class="spinner small" /> : 'OceanofPDF wants a quick check — tap'}
        </button>
      )}
      <div class="src-list">
        {hits.flatMap((item) => oceanFormatsOf(item).map((f) => <SourceLikeRow key={item.id + f} item={item} format={f} />))}
      </div>
    </div>
  );
}
