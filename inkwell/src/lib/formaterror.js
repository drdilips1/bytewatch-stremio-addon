// "This file format can't be played (ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED)" said nothing
// you could act on (user, 29 Nov: a phone book of 28 parts). With the file's name: what it is and
// what to do — Android's player can't play WMA at all; anything else is usually a file that's
// still downloading or damaged.
const EXT = /\.([a-z0-9]{2,5})(?:$|[?#])/i;

export function explainFormatError(msg, fileName = '') {
  const m = String(msg || '');
  if (!/PARSING_CONTAINER|format can't be played|UNSUPPORTED|MALFORMED/i.test(m)) return m;
  let name = String(fileName || '');
  try {
    name = decodeURIComponent(name);
  } catch {}
  const ext = (EXT.exec(name.split('/').pop() || '')?.[1] || '').toLowerCase();
  if (ext === 'wma') return "This audiobook is in WMA files, which Android can't play. Convert them to MP3 or M4B (or play another copy from the book page).";
  if (ext === 'aax' || ext === 'aa') return "This is an Audible file (.aax), locked to Audible's app. Play another copy from the book page.";
  if (/^(part|crdownload|tmp|!qb)$/.test(ext)) return 'This file is still downloading. Wait until it has finished, then play again.';
  return `This file can't be played${ext ? ` (.${ext})` : ''} — it may still be downloading, or be damaged. Try another copy from the book page.`;
}
