import { EMBED_ORIGINS } from './embed-origins';
import { optionalShortLinks,
  MAX_SHORTS,
  newShortLinks,
  isShortKey,
  shortEmbedUrl,
  shortKey,
  shortLabel,
  splitLinks,
} from './short-link';

describe('short links', () => {
  /** The same list as the backend's `ShortLinksTest.SHARED_CASES`, same order; change both together. */
  const SHARED_CASES: [string, string | null][] = [
    // accepted: YouTube, every form the trailer takes (plan.md Feature 7)
    ['https://www.youtube.com/shorts/xizCjjwdhIw', 'xizCjjwdhIw'],
    ['https://youtube.com/shorts/auQMz7wBCM0?si=abc', 'auQMz7wBCM0'],
    ['youtube.com/shorts/auQMz7wBCM0/', 'auQMz7wBCM0'],
    ['https://m.youtube.com/shorts/auQMz7wBCM0', 'auQMz7wBCM0'],
    ['  https://www.youtube.com/watch?v=dQw4w9WgXcQ\t', 'dQw4w9WgXcQ'],
    ['https://youtu.be/dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['https://www.youtube.com/embed/dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['https://www.youtube.com/live/dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    ['dQw4w9WgXcQ', 'dQw4w9WgXcQ'],
    // rejected
    ['', null],
    ['   ', null],
    ['https://www.dailymotion.com/video/x8abc12', null],
    ['https://dai.ly/x8abc12', null],
    ['dailymotion:x8abc12', null],
    ['https://vimeo.com/123456789', null],
    ['https://www.youtube.com/playlist?list=PL123', null],
    ['https://www.youtube.com/@somechannel', null],
    ['https://www.youtube.com/shorts/dQw4w9WgXc', null],
    ['DHYnmSYppVC1', null],
    ['https://www.youtube.com/watch?v=dQw4w9WgXcQ&x=' + 'a'.repeat(2000), null],
    // rejected: Instagram (removed in step 30.10; its links and the old stored form are ordinary invalid links)
    ['https://www.instagram.com/reel/DHYnmSYppVC', null],
    ['https://www.instagram.com/reel/DAZrdwpMEiv/?igsh=MWQ1ZGUxMzBkMA==', null],
    ['instagram.com/reels/DAZrdwpMEiv', null],
    ['www.instagram.com/p/C1a2B3c4D5e/', null],
    ['https://www.instagram.com/tv/B_a-1zZ', null],
    ['instagram:DHYnmSYppVC', null],
  ];

  it.each(SHARED_CASES)('%j -> %j', (input, key) => {
    expect(shortKey(input)).toBe(key);
  });

  it('reads no key from nothing', () => {
    expect(shortKey(null)).toBeNull();
    expect(shortKey(undefined)).toBeNull();
  });

  it('tells a stored key exactly', () => {
    expect(isShortKey('xizCjjwdhIw')).toBe(true);
    expect(isShortKey('a-b_c-d_e-f')).toBe(true);
    expect(isShortKey(' xizCjjwdhIw')).toBe(false);
    expect(isShortKey('https://youtu.be/xizCjjwdhIw')).toBe(false);
    expect(isShortKey('dailymotion:x8abc12')).toBe(false);
    expect(isShortKey('instagram:DHYnmSYppVC')).toBe(false);
    expect(isShortKey(42)).toBe(false);
    expect(isShortKey(null)).toBe(false);
  });

  it('splits pasted text at spaces and line breaks', () => {
    expect(splitLinks('  a  b\nc\r\n\td ')).toEqual(['a', 'b', 'c', 'd']);
    expect(splitLinks('   \n ')).toEqual([]);
    expect(MAX_SHORTS).toBe(20);
  });

  it('builds the player URL under the framed origin only', () => {
    expect(shortEmbedUrl('xizCjjwdhIw', 'http://127.0.0.1:8080')).toBe(
      'https://www.youtube-nocookie.com/embed/xizCjjwdhIw?autoplay=1&controls=0&enablejsapi=1&fs=0&iv_load_policy=3' +
        '&playsinline=1&rel=0&origin=http%3A%2F%2F127.0.0.1%3A8080',
    );
    for (const key of ['xizCjjwdhIw', 'a-b_c-d_e-f']) {
      const url = shortEmbedUrl(key, 'https://app.example');
      expect(EMBED_ORIGINS.some((origin) => url.startsWith(origin + '/'))).toBe(true);
    }
    // the backend's SecurityConfig.EMBED_FRAME_ORIGINS, same order
    expect(EMBED_ORIGINS).toEqual(['https://www.youtube-nocookie.com']);
    for (const bad of ['dailymotion:x8abc12', 'instagram:DHYnmSYppVC', 'https://youtu.be/xizCjjwdhIw', 'x', '']) {
      expect(() => shortEmbedUrl(bad, 'http://x')).toThrow();
    }
  });

  it('labels a short by its title, else "YouTube short"', () => {
    expect(shortLabel({ video: 'xizCjjwdhIw', title: 'Puppies' })).toBe('Puppies');
    expect(shortLabel({ video: 'xizCjjwdhIw' })).toBe('YouTube short');
    expect(shortLabel({ video: 'xizCjjwdhIw', title: '' })).toBe('YouTube short');
  });

  it("checks the add field's links before they are sent", () => {
    expect(newShortLinks('  \n', [])).toEqual({ error: 'Paste a link first' });
    expect(newShortLinks('https://youtu.be/xizCjjwdhIw nope', [])).toEqual({
      error: 'Not a YouTube Short link',
    });
    expect(newShortLinks('https://www.instagram.com/reel/DHYnmSYppVC', [])).toEqual({
      error: 'Not a YouTube Short link',
    });
    expect(newShortLinks('https://youtu.be/xizCjjwdhIw', ['xizCjjwdhIw'])).toEqual({
      error: 'That short is already added',
    });
    expect(newShortLinks('xizCjjwdhIw https://www.youtube.com/shorts/xizCjjwdhIw', [])).toEqual({
      error: 'That short is already added',
    });
    const nineteen = Array.from({ length: 19 }, (_, i) => `nineteen-${String(i).padStart(2, '0')}`);
    expect(newShortLinks('moreAAAAAAA moreBBBBBBB', nineteen)).toEqual({
      error: '20 shorts at most. Remove one to add another.',
    });
    expect(newShortLinks(' https://youtu.be/xizCjjwdhIw\nauQMz7wBCM0 ', nineteen.slice(1))).toEqual({
      links: ['https://youtu.be/xizCjjwdhIw', 'auQMz7wBCM0'],
    });
  });
});

describe('optionalShortLinks', () => {
  it('takes an empty field, else checks like the add field of an entry without shorts', () => {
    expect(optionalShortLinks(' \n ')).toEqual({ links: [] });
    expect(optionalShortLinks('xizCjjwdhIw auQMz7wBCM0')).toEqual({ links: ['xizCjjwdhIw', 'auQMz7wBCM0'] });
    expect(optionalShortLinks('xizCjjwdhIw xizCjjwdhIw')).toEqual({ error: 'That short is already added' });
    expect(optionalShortLinks('nope')).toEqual({ error: 'Not a YouTube Short link' });
  });
});
