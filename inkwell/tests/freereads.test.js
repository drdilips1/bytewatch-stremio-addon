// Free to read: an archive.org item's open files (not lending-only copies, no huge scan PDF when
// there's an EPUB), and Open Library's public books becoming ordinary ebook rows.
import { describe, it, expect, vi } from 'vitest';

vi.mock('../src/lib/http.js', () => ({
  getText: async () => '',
  getJson: async (url) => {
    if (url.includes('openlibrary.org'))
      return { docs: [{ title: 'Dracula', author_name: ['Bram Stoker'], ebook_access: 'public', ia: ['dracula00stok_8'] }, { title: 'Dracula', author_name: ['Bram Stoker'], ebook_access: 'borrowable', ia: ['lent'] }] };
    return { files: [{ name: 'dracula00stok_8.epub', size: '6206808' }, { name: 'dracula00stok_8.pdf', size: '216484443' }, { name: 'dracula00stok_8_lcp.epub', size: '100' }] };
  },
}));
const { iaFiles, iaSearch } = await import('../src/sources/freereads.js');

describe('Free to read', () => {
  it('keeps open files only', () => {
    expect(iaFiles({ files: [{ name: 'a_lcp.epub' }, { name: 'a.pdf', size: '10' }] }).map(([f]) => f)).toEqual(['PDF']);
    expect(iaFiles({ metadata: { 'access-restricted-item': 'true' }, files: [{ name: 'a.epub' }] })).toEqual([]);
  });
  it('finds the public copy as an EPUB row (the 216 MB scan PDF left out)', async () => {
    const r = await iaSearch('Dracula', 'Bram Stoker');
    expect(r).toHaveLength(1);
    expect(r[0]).toMatchObject({ addon: 'Internet Archive', format: 'EPUB', link: 'https://archive.org/download/dracula00stok_8/dracula00stok_8.epub', contentType: 'ebook', cache: { any: false } });
  });
});
