import { embedUrl, isTrailerKey, trailerKey, watchUrl } from './trailer-link';

describe('trailer links', () => {
  /** The same list as the backend's `TrailerLinksTest.SHARED_CASES`; change both together. */
  const SHARED_CASES: [string, string | null][] = [
    // accepted: a bare key, and the usual link forms
    ['dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['  dQw4w9WgXcQ\t', 'dQw4w9WgXcQ'],
    ['\ndQw4w9WgXcQ\r\n', 'dQw4w9WgXcQ'],
    ['a-b_c-d_e-f', 'a-b_c-d_e-f'],
    ['https://www.youtube.com/watch?v=dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['http://youtube.com/watch?v=dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['www.youtube.com/watch?v=dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['youtube.com/watch?v=dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['HTTPS://WWW.YouTube.com/watch?v=dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['https://m.youtube.com/watch?v=dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['https://music.youtube.com/watch?v=dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['https://www.youtube.com/watch?feature=share&v=dQw4w9WgXcQ&t=42s', 'dQw4w9WgXcQ'],
    ['https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL123&index=2', 'dQw4w9WgXcQ'],
    ['https://www.youtube.com/watch/?v=dQw4w9WgXcQ#comments', 'dQw4w9WgXcQ'],
    ['https://youtu.be/dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['youtu.be/dQw4w9WgXcQ?si=abc&t=10', 'dQw4w9WgXcQ'],
    ['https://youtu.be/dQw4w9WgXcQ/', 'dQw4w9WgXcQ'],
    ['https://www.youtube.com/embed/dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['https://www.youtube.com/embed/dQw4w9WgXcQ?autoplay=1', 'dQw4w9WgXcQ'],
    ['https://www.youtube.com/shorts/dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['https://www.youtube.com/live/dQw4w9WgXcQ?feature=share', 'dQw4w9WgXcQ'],
    ['https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['youtube-nocookie.com/embed/dQw4w9WgXcQ/', 'dQw4w9WgXcQ'],
    // rejected
    ['', null],
    ['   ', null],
    ['dQw4w9WgXc', null],
    ['dQw4w9WgXcQQ', null],
    ['dQw4w9WgXc!', null],
    ['dQw4w 9WgXcQ', null],
    // only characters up to U+0020 are trimmed, on both sides (review of step 16)
    ['dQw4w9WgXcQ\u00a0', null],
    ['\u2003dQw4w9WgXcQ', null],
    ['https://vimeo.com/123456789', null],
    ['https://youtube.com.example.org/watch?v=dQw4w9WgXcQ', null],
    ['https://notyoutube.com/watch?v=dQw4w9WgXcQ', null],
    ['https://www.youtube.com.evil/watch?v=dQw4w9WgXcQ', null],
    ['https://user@www.youtube.com/watch?v=dQw4w9WgXcQ', null],
    ['https://www.youtube.com:8443/watch?v=dQw4w9WgXcQ', null],
    ['ftp://www.youtube.com/watch?v=dQw4w9WgXcQ', null],
    ['javascript:alert(1)//youtube.com/watch?v=dQw4w9WgXcQ', null],
    ['data:text/html,dQw4w9WgXcQ', null],
    ['//www.youtube.com/watch?v=dQw4w9WgXcQ', null],
    ['https://www.youtube.com/watch', null],
    ['https://www.youtube.com/watch?vv=dQw4w9WgXcQ', null],
    ['https://www.youtube.com/watch?v=dQw4w9WgXc', null],
    ['https://www.youtube.com/watch?v=dQw4w9WgXcQx', null],
    ['https://www.youtube.com/watch?list=PL123&v=', null],
    ['https://www.youtube.com/playlist?list=PL123', null],
    ['https://www.youtube.com/@somechannel', null],
    ['https://www.youtube.com/dQw4w9WgXcQ', null],
    ['https://youtu.be/', null],
    ['https://youtu.be/watch?v=dQw4w9WgXcQ', null],
    ['https://www.youtube-nocookie.com/watch?v=dQw4w9WgXcQ', null],
    ['https://www.youtube.com/Watch?v=dQw4w9WgXcQ', null],
    ['https://www.youtube.com/watch?v=dQw4w9WgXcQ extra', null],
    ['https://www.youtube.com/watch?v=dQw4w9WgXcQ\u00e9', null],
    ['https://www.youtube.com/watch?v=dQw4w9WgXcQ&x=' + 'a'.repeat(2000), null],
  ];

  it.each(SHARED_CASES)('%s -> %s (like the backend)', (input, key) => {
    expect(trailerKey(input)).toBe(key);
  });

  it('absent is no key', () => {
    expect(trailerKey(null)).toBeNull();
    expect(trailerKey(undefined)).toBeNull();
  });

  it('a key is exactly 11 characters of the alphabet', () => {
    expect(isTrailerKey('dQw4w9WgXcQ')).toBe(true);
    expect(isTrailerKey(' dQw4w9WgXcQ')).toBe(false);
    expect(isTrailerKey('https://youtu.be/dQw4w9WgXcQ')).toBe(false);
    expect(isTrailerKey(undefined)).toBe(false);
  });

  it('builds the watch link and the no-cookie embed URL, and only from a key', () => {
    expect(watchUrl('dQw4w9WgXcQ')).toBe('https://www.youtube.com/watch?v=dQw4w9WgXcQ');
    expect(trailerKey(watchUrl('a-b_c-d_e-f'))).toBe('a-b_c-d_e-f');
    expect(embedUrl('dQw4w9WgXcQ')).toBe('https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ?autoplay=1&rel=0');
    expect(() => embedUrl('"><script>')).toThrow();
    expect(() => embedUrl('https://evil.example/x')).toThrow();
  });
});
