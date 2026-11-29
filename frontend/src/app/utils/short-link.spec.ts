import { EMBED_ORIGINS } from './embed-origins';
import {
  MAX_SHORTS,
  newShortLinks,
  shortEmbedOrigin,
  shortEmbedUrl,
  shortKey,
  shortLabel,
  shortSite,
  sourceUrl,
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
    // accepted: Instagram
    ['https://www.instagram.com/reel/DHYnmSYppVC', 'instagram:DHYnmSYppVC'],
    ['https://www.instagram.com/reel/DHYnmSYppVC/', 'instagram:DHYnmSYppVC'],
    ['https://www.instagram.com/reel/DAZrdwpMEiv/?igsh=MWQ1ZGUxMzBkMA==', 'instagram:DAZrdwpMEiv'],
    ['http://instagram.com/reel/DAZrdwpMEiv#x', 'instagram:DAZrdwpMEiv'],
    ['instagram.com/reels/DAZrdwpMEiv', 'instagram:DAZrdwpMEiv'],
    ['www.instagram.com/p/C1a2B3c4D5e/', 'instagram:C1a2B3c4D5e'],
    ['HTTPS://WWW.Instagram.COM/tv/B_a-1zZ', 'instagram:B_a-1zZ'],
    ['https://www.instagram.com/some.user_1/reel/DHYnmSYppVC/', 'instagram:DHYnmSYppVC'],
    ['https://www.instagram.com/someuser/p/C1a2B3c4D5e', 'instagram:C1a2B3c4D5e'],
    ['https://www.instagram.com/reel/abcde', 'instagram:abcde'],
    ['https://www.instagram.com/reel/' + 'a'.repeat(64), 'instagram:' + 'a'.repeat(64)],
    ['instagram:DHYnmSYppVC', 'instagram:DHYnmSYppVC'],
    ['\ninstagram:DHYnmSYppVC ', 'instagram:DHYnmSYppVC'],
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
    ['https://www.instagram.com/share/reel/BAbcdEfgh', null],
    ['https://www.instagram.com/share/BAbcdEfgh/', null],
    ['https://www.instagram.com/someuser/', null],
    ['https://www.instagram.com/someuser', null],
    ['https://www.instagram.com/stories/someuser/3456789012345678901/', null],
    ['https://www.instagram.com/reels/audio/1234567890123456/', null],
    ['https://www.instagram.com/reels/audio/', null],
    ['https://www.instagram.com/reel/', null],
    ['https://www.instagram.com/reel/abcd', null],
    ['https://www.instagram.com/reel/' + 'a'.repeat(65), null],
    ['https://www.instagram.com/reel/DHYnm.SYppVC', null],
    ['https://www.instagram.com/reel/DHYnmSYppVC/extra', null],
    ['https://www.instagram.com/a/b/reel/DHYnmSYppVC', null],
    ['https://www.instagram.com/explore/tags/dogs/', null],
    ['https://m.instagram.com/reel/DHYnmSYppVC', null],
    ['https://instagr.am/p/DHYnmSYppVC', null],
    ['https://www.instagram.com.example.org/reel/DHYnmSYppVC', null],
    ['https://notinstagram.com/reel/DHYnmSYppVC', null],
    ['https://user@www.instagram.com/reel/DHYnmSYppVC', null],
    ['https://www.instagram.com:443/reel/DHYnmSYppVC', null],
    ['ftp://www.instagram.com/reel/DHYnmSYppVC', null],
    ['javascript:alert(1)//www.instagram.com/reel/DHYnmSYppVC', null],
    ['//www.instagram.com/reel/DHYnmSYppVC', null],
    ['https://www.instagram.com/reel/DHYnmSYppVC extra', null],
    ['https://www.instagram.com/reel/DHYnmSYppVCé', null],
    ['https://www.instagram.com/reel/DHYnmSYppVC ', null],
    ['Instagram:DHYnmSYppVC', null],
    ['instagram:', null],
    ['instagram:abcd', null],
    ['instagram:DHYnmSYppVC/', null],
    ['DHYnmSYppVC1', null],
    ['https://www.instagram.com/reel/DHYnmSYppVC?x=' + 'a'.repeat(2000), null],
  ];

  it.each(SHARED_CASES)('%j -> %j', (input, key) => {
    expect(shortKey(input)).toBe(key);
  });

  it('reads no key from nothing', () => {
    expect(shortKey(null)).toBeNull();
    expect(shortKey(undefined)).toBeNull();
  });

  it('tells the site of a stored key only', () => {
    expect(shortSite('xizCjjwdhIw')).toBe('YOUTUBE');
    expect(shortSite('instagram:DHYnmSYppVC')).toBe('INSTAGRAM');
    expect(shortSite('dailymotion:x8abc12')).toBeNull();
    expect(shortSite('https://www.instagram.com/reel/DHYnmSYppVC')).toBeNull();
    expect(shortSite(' instagram:DHYnmSYppVC')).toBeNull();
    expect(shortSite(42)).toBeNull();
  });

  it('splits pasted text at spaces and line breaks', () => {
    expect(splitLinks('  a  b\nc\r\n\td ')).toEqual(['a', 'b', 'c', 'd']);
    expect(splitLinks('   \n ')).toEqual([]);
    expect(MAX_SHORTS).toBe(20);
  });

  it('builds the source page of a short, which reads back to the same key', () => {
    expect(sourceUrl('xizCjjwdhIw')).toBe('https://www.youtube.com/shorts/xizCjjwdhIw');
    expect(sourceUrl('instagram:DHYnmSYppVC')).toBe('https://www.instagram.com/p/DHYnmSYppVC/');
    for (const key of ['xizCjjwdhIw', 'a-b_c-d_e-f', 'instagram:DHYnmSYppVC', 'instagram:B_a-1zZ']) {
      expect(shortKey(sourceUrl(key))).toBe(key);
    }
    expect(() => sourceUrl('dailymotion:x8abc12')).toThrow();
  });

  it('builds the player URLs under the framed origins only', () => {
    expect(shortEmbedUrl('xizCjjwdhIw', 'http://127.0.0.1:8080')).toBe(
      'https://www.youtube-nocookie.com/embed/xizCjjwdhIw?autoplay=1&enablejsapi=1&playsinline=1&rel=0' +
        '&origin=http%3A%2F%2F127.0.0.1%3A8080',
    );
    expect(shortEmbedUrl('instagram:DHYnmSYppVC', 'http://x')).toBe(
      'https://www.instagram.com/p/DHYnmSYppVC/embed/',
    );
    for (const key of ['xizCjjwdhIw', 'instagram:DHYnmSYppVC', 'instagram:' + 'a'.repeat(64)]) {
      const url = shortEmbedUrl(key, 'https://app.example');
      expect(EMBED_ORIGINS.some((origin) => url.startsWith(origin + '/'))).toBe(true);
      expect(url.startsWith(shortEmbedOrigin(key) + '/')).toBe(true);
    }
    // the backend's SecurityConfig.EMBED_FRAME_ORIGINS, same order
    expect(EMBED_ORIGINS).toEqual(['https://www.youtube-nocookie.com', 'https://www.instagram.com']);
    for (const bad of ['dailymotion:x8abc12', 'https://www.instagram.com/reel/DHYnmSYppVC', 'x', '']) {
      expect(() => shortEmbedUrl(bad, 'http://x')).toThrow();
      expect(() => shortEmbedOrigin(bad)).toThrow();
    }
  });

  it('labels a short by its title or its site', () => {
    expect(shortLabel({ video: 'xizCjjwdhIw', title: 'Puppies' })).toBe('Puppies');
    expect(shortLabel({ video: 'xizCjjwdhIw' })).toBe('YouTube short');
    expect(shortLabel({ video: 'instagram:DHYnmSYppVC' })).toBe('Instagram reel');
  });

  it("checks the add field's links before they are sent", () => {
    expect(newShortLinks('  \n', [])).toEqual({ error: 'Paste a link first' });
    expect(newShortLinks('https://youtu.be/xizCjjwdhIw nope', [])).toEqual({
      error: 'Not a YouTube Short or Instagram Reel link',
    });
    expect(newShortLinks('https://youtu.be/xizCjjwdhIw', ['xizCjjwdhIw'])).toEqual({
      error: 'That short is already added',
    });
    expect(newShortLinks('xizCjjwdhIw https://www.youtube.com/shorts/xizCjjwdhIw', [])).toEqual({
      error: 'That short is already added',
    });
    const nineteen = Array.from({ length: 19 }, (_, i) => `instagram:reel${String(i).padStart(2, '0')}x`);
    expect(newShortLinks('instagram:moreAAA instagram:moreBBB', nineteen)).toEqual({
      error: '20 shorts at most. Remove one to add another.',
    });
    expect(newShortLinks(' https://youtu.be/xizCjjwdhIw\ninstagram:DHYnmSYppVC ', nineteen.slice(1))).toEqual({
      links: ['https://youtu.be/xizCjjwdhIw', 'instagram:DHYnmSYppVC'],
    });
  });
});
