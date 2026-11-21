import { checkedPictureUrl, tmdbProfileUrl } from './picture-url';

const isPictureUrl = (raw: string | null | undefined) => checkedPictureUrl(raw) !== null;

/** The same cases as the backend's PictureUrlsTest (keep both lists identical). */
describe('picture URL rule', () => {
  it('accepts http and https URLs with a host', () => {
    for (const ok of [
      'https://image.tmdb.org/t/p/w185/abc.jpg',
      'http://example.org/a.png',
      'HTTPS://Example.org/a.jpg',
      'https://example.org:8443/a.jpg?size=2#top',
      'https://example.org',
      'https://example.org/' + 'a'.repeat(1980),
      'https://m.media-amazon.com/images/M/MV5B@._V1_.jpg',
    ]) {
      expect(isPictureUrl(ok)).toBe(true);
    }
    expect(checkedPictureUrl('  https://example.org/a.jpg\t')).toBe('https://example.org/a.jpg');
  });

  it('refuses everything else', () => {
    for (const bad of [
      null,
      undefined,
      '',
      '   ',
      'javascript:alert(1)',
      'data:image/png;base64,AAAA',
      'ftp://example.org/a.jpg',
      'file:///etc/passwd',
      '//example.org/a.jpg',
      '/a.jpg',
      'example.org/a.jpg',
      'https://',
      'https:///a.jpg',
      'https://user:pw@example.org/a.jpg',
      'https://user@example.org/a.jpg',
      'https://example.org/a b.jpg',
      'https://example.org/a\u0000.jpg',
      'https://example.org/a\n.jpg',
      'https://example.org/a .jpg',
      'https:example.org',
      'https://example.org/' + 'a'.repeat(1981),
      'https://e.com/a|b.jpg',
      'https://e.com/img[1].jpg',
      'https://e.com/a%zz.jpg',
      'https://e.com/a"b.jpg',
      'https://e.com/a{b}.jpg',
    ]) {
      expect(isPictureUrl(bad)).toBe(false);
    }
  });

  it("builds TMDB's profile photo URL", () => {
    expect(tmdbProfileUrl('/abc.jpg')).toBe('https://image.tmdb.org/t/p/w185/abc.jpg');
    expect(tmdbProfileUrl(undefined)).toBeNull();
    expect(tmdbProfileUrl('abc.jpg')).toBeNull();
  });
});
