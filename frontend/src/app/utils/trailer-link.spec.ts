import { EMBED_ORIGINS } from './embed-origins';
import {
  embedUrl,
  isTrailerKey,
  trailerKey,
  trailerSite,
  watchUrl,
} from './trailer-link';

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
    // accepted: Dailymotion links in every form, and the stored form (step 29, plan.md Feature 21)
    ['https://www.dailymotion.com/video/x8abc12', 'dailymotion:x8abc12'],
    ['http://dailymotion.com/video/x8abc12', 'dailymotion:x8abc12'],
    ['www.dailymotion.com/video/x8abc12', 'dailymotion:x8abc12'],
    ['dailymotion.com/video/x8abc12', 'dailymotion:x8abc12'],
    ['HTTPS://WWW.Dailymotion.COM/video/x8abc12', 'dailymotion:x8abc12'],
    ['https://m.dailymotion.com/video/x8abc12', 'dailymotion:x8abc12'],
    ['https://www.dailymotion.com/video/x8abc12/', 'dailymotion:x8abc12'],
    ['https://www.dailymotion.com/video/x8abc12?playlist=x6hynp&start=30', 'dailymotion:x8abc12'],
    ['https://www.dailymotion.com/video/x8abc12#t=30', 'dailymotion:x8abc12'],
    ['https://www.dailymotion.com/video/x7tgad0_some-title_news', 'dailymotion:x7tgad0'],
    ['https://www.dailymotion.com/video/x7tgad0_some-title_news/?a=b', 'dailymotion:x7tgad0'],
    ['https://www.dailymotion.com/embed/video/x8abc12', 'dailymotion:x8abc12'],
    ['dailymotion.com/embed/video/x8abc12/?autoplay=1', 'dailymotion:x8abc12'],
    ['https://www.dailymotion.com/video/k1AbC9', 'dailymotion:k1AbC9'],
    ['https://www.dailymotion.com/video/x8Ab', 'dailymotion:x8Ab'],
    ['https://www.dailymotion.com/video/xAbCdEfGhIjKlMnOpQrS', 'dailymotion:xAbCdEfGhIjKlMnOpQrS'],
    ['https://dai.ly/x8abc12', 'dailymotion:x8abc12'],
    ['dai.ly/x8abc12/', 'dailymotion:x8abc12'],
    ['http://DAI.LY/k8abc12?start=5', 'dailymotion:k8abc12'],
    ['https://geo.dailymotion.com/player.html?video=x8abc12', 'dailymotion:x8abc12'],
    ['geo.dailymotion.com/player.html?mute=1&video=x8abc12&start=30', 'dailymotion:x8abc12'],
    ['https://geo.dailymotion.com/player/xyz12.html?video=x8abc12', 'dailymotion:x8abc12'],
    [
      'https://geo.dailymotion.com/player/xyz12.html?video=x8abc12&queue-enable=false#top',
      'dailymotion:x8abc12',
    ],
    ['dailymotion:x8abc12', 'dailymotion:x8abc12'],
    ['  dailymotion:k8abc12\t', 'dailymotion:k8abc12'],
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
    // rejected: Dailymotion inputs (step 29)
    ['https://www.dailymotion.com/playlist/x6hynp', null],
    ['https://www.dailymotion.com/user/name', null],
    ['https://www.dailymotion.com/', null],
    ['dailymotion.com', null],
    ['https://www.dailymotion.com/video/', null],
    ['https://www.dailymotion.com/video/a8abc12', null],
    ['https://www.dailymotion.com/video/x8ab-c12', null],
    ['https://www.dailymotion.com/video/x8a', null],
    ['https://www.dailymotion.com/video/xAbCdEfGhIjKlMnOpQrSt', null],
    ['https://www.dailymotion.com/embed/x8abc12', null],
    ['https://www.dailymotion.com/video/x8abc12/extra', null],
    ['https://dai.ly/', null],
    ['https://dai.ly/a8abc12', null],
    ['https://dai.ly/video/x8abc12', null],
    ['https://geo.dailymotion.com/player.html', null],
    ['https://geo.dailymotion.com/player.html?playlist=x6hynp', null],
    ['https://geo.dailymotion.com/player.html?video=a8abc12', null],
    ['https://geo.dailymotion.com/player.html?video=x8abc12x8abc12x8abc12', null],
    ['https://geo.dailymotion.com/player.html?video=a8abc12&video=x8abc12', null],
    ['https://geo.dailymotion.com/player/xy-z.html?video=x8abc12', null],
    ['https://geo.dailymotion.com/video/x8abc12', null],
    ['x8abc12', null],
    ['Dailymotion:x8abc12', null],
    ['dailymotion:', null],
    ['dailymotion:a8abc12', null],
    ['dailymotion:x8abc12/', null],
    ['dailymotion:x8ab-c12', null],
    ['vimeo:123456', null],
    ['https://dailymotion.com.example.org/video/x8abc12', null],
    ['https://notdailymotion.com/video/x8abc12', null],
    ['https://dailymotion.com:443/video/x8abc12', null],
    ['https://user@dailymotion.com/video/x8abc12', null],
    ['ftp://www.dailymotion.com/video/x8abc12', null],
    ['javascript:alert(1)//dailymotion.com/video/x8abc12', null],
    ['data:text/html,dailymotion.com/video/x8abc12', null],
    ['https://www.dailymotion.com/video/x8abc12 extra', null],
    ['https://www.dailymotion.com/video/x8abc12é', null],
  ];

  it.each(SHARED_CASES)('%s -> %s (like the backend)', (input, key) => {
    expect(trailerKey(input)).toBe(key);
  });

  it('absent is no key', () => {
    expect(trailerKey(null)).toBeNull();
    expect(trailerKey(undefined)).toBeNull();
  });

  it('a key is a bare YouTube key or the stored Dailymotion form, exactly', () => {
    expect(isTrailerKey('dQw4w9WgXcQ')).toBe(true);
    expect(isTrailerKey('dailymotion:x8abc12')).toBe(true);
    expect(isTrailerKey('dailymotion:k8abc12')).toBe(true);
    expect(isTrailerKey(' dQw4w9WgXcQ')).toBe(false);
    expect(isTrailerKey(' dailymotion:x8abc12')).toBe(false);
    expect(isTrailerKey('dailymotion:a8abc12')).toBe(false);
    expect(isTrailerKey('Dailymotion:x8abc12')).toBe(false);
    expect(isTrailerKey('x8abc12')).toBe(false);
    expect(isTrailerKey('https://youtu.be/dQw4w9WgXcQ')).toBe(false);
    expect(isTrailerKey('https://www.dailymotion.com/video/x8abc12')).toBe(false);
    expect(isTrailerKey(undefined)).toBe(false);
  });

  it('knows the site of a stored key', () => {
    expect(trailerSite('dQw4w9WgXcQ')).toBe('YOUTUBE');
    expect(trailerSite('dailymotion:x8abc12')).toBe('DAILYMOTION');
    expect(trailerSite('x8abc12')).toBeNull();
    expect(trailerSite('dailymotion:')).toBeNull();
    expect(trailerSite('https://youtu.be/dQw4w9WgXcQ')).toBeNull();
    expect(trailerSite(null)).toBeNull();
    expect(trailerSite(42)).toBeNull();
  });

  it('the watch link of a stored key reads back to the same key, for both sites', () => {
    expect(watchUrl('dQw4w9WgXcQ')).toBe('https://www.youtube.com/watch?v=dQw4w9WgXcQ');
    expect(watchUrl('dailymotion:x8abc12')).toBe('https://www.dailymotion.com/video/x8abc12');
    for (const key of [
      'a-b_c-d_e-f',
      'dQw4w9WgXcQ',
      'dailymotion:x8abc12',
      'dailymotion:k1AbC9',
      'dailymotion:xAbCdEfGhIjKlMnOpQrS',
    ]) {
      expect(trailerKey(watchUrl(key))).toBe(key);
    }
  });

  it('builds the embed URL for a YouTube key only, under the framed origin', () => {
    expect(embedUrl('dQw4w9WgXcQ')).toBe(
      'https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ?autoplay=1&rel=0',
    );
    for (const key of ['dQw4w9WgXcQ', 'a-b_c-d_e-f']) {
      expect(EMBED_ORIGINS.some((origin) => embedUrl(key).startsWith(origin + '/'))).toBe(true);
    }
    // the backend's SecurityConfig.EMBED_FRAME_ORIGINS, same order (step 30: YouTube and Instagram)
    expect(EMBED_ORIGINS).toEqual(['https://www.youtube-nocookie.com', 'https://www.instagram.com']);
    // Dailymotion is never embedded (step 29.7): its trailers open the watch page in a new tab
    expect(() => embedUrl('dailymotion:x8abc12')).toThrow(/not a YouTube trailer key/);
    expect(() => embedUrl('dailymotion:k1AbC9')).toThrow();
    expect(() => embedUrl('"><script>')).toThrow();
    expect(() => embedUrl('https://evil.example/x')).toThrow();
    expect(() => embedUrl('https://www.dailymotion.com/video/x8abc12')).toThrow();
    expect(() => embedUrl('x8abc12')).toThrow();
    expect(() => embedUrl('dailymotion:')).toThrow();
    expect(() => embedUrl('dailymotion:x8abc12&autoplay=1')).toThrow();
  });
});
