import { ComponentFixture, TestBed } from '@angular/core/testing';
import { PlayerInfo } from '../../utils/youtube-player';
import { SOURCE_BUTTON_BOTTOM, ShortsCommand, ShortsPlayerComponent } from './shorts-player.component';

describe('ShortsPlayerComponent', () => {
  let fixture: ComponentFixture<ShortsPlayerComponent>;
  let infos: PlayerInfo[];
  let ended: number;

  async function render(video: string, inputs: Record<string, unknown> = {}) {
    fixture = TestBed.createComponent(ShortsPlayerComponent);
    fixture.componentRef.setInput('video', video);
    for (const [k, v] of Object.entries(inputs)) fixture.componentRef.setInput(k, v);
    infos = [];
    ended = 0;
    fixture.componentInstance.info.subscribe((i) => infos.push(i));
    fixture.componentInstance.ended.subscribe(() => ended++);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const frame = () => el().querySelector('iframe') as HTMLIFrameElement;
  const YT = 'https://www.youtube-nocookie.com';

  /** Spies on what the app posts to the frame (the messages as parsed objects). */
  function posted(): { calls: unknown[]; origins: string[] } {
    const calls: unknown[] = [];
    const origins: string[] = [];
    vi.spyOn(frame().contentWindow as Window, 'postMessage').mockImplementation(((m: string, o: string) => {
      calls.push(JSON.parse(m));
      origins.push(o);
    }) as never);
    return { calls, origins };
  }

  function fromFrame(data: unknown, origin = YT, source: unknown = frame().contentWindow) {
    window.dispatchEvent(new MessageEvent('message', { data: JSON.stringify(data), origin, source: source as Window }));
  }

  it('frames a YouTube short from the no-cookie origin without cookies, with the source button above its controls', async () => {
    await render('xizCjjwdhIw', { label: 'Puppies' });
    const f = frame();
    expect(f.getAttribute('src')).toBe(
      `${YT}/embed/xizCjjwdhIw?autoplay=1&enablejsapi=1&playsinline=1&rel=0&origin=${encodeURIComponent(location.origin)}`,
    );
    expect(f.hasAttribute('credentialless')).toBe(true);
    expect(f.hasAttribute('sandbox')).toBe(false);
    expect(f.getAttribute('referrerpolicy')).toBe('strict-origin-when-cross-origin');
    expect(f.getAttribute('title')).toBe('Puppies');
    const source = el().querySelector('a.source') as HTMLAnchorElement;
    expect(source.getAttribute('href')).toBe('https://www.youtube.com/shorts/xizCjjwdhIw');
    expect(source.getAttribute('target')).toBe('_blank');
    expect(source.getAttribute('rel')).toBe('noopener noreferrer');
    expect(source.getAttribute('aria-label')).toBe('Open on YouTube');
    expect(source.style.bottom).toBe(`${SOURCE_BUTTON_BOTTOM.YOUTUBE}px`);
    expect(el().querySelector('.progress')).not.toBeNull();
  });

  it('frames an Instagram reel sandboxed without same-origin, scaled from 326 px, with no progress bar', async () => {
    await render('instagram:DHYnmSYppVC');
    const f = frame();
    expect(f.getAttribute('src')).toBe('https://www.instagram.com/p/DHYnmSYppVC/embed/');
    expect(f.hasAttribute('credentialless')).toBe(true);
    expect(f.getAttribute('sandbox')).toBe(
      'allow-scripts allow-popups allow-popups-to-escape-sandbox allow-presentation',
    );
    expect(f.getAttribute('scrolling')).toBe('no');
    expect(f.style.width).toBe('326px');
    expect(f.style.transform).toMatch(/^scale\(0\.77/);
    const source = el().querySelector('a.source') as HTMLAnchorElement;
    expect(source.getAttribute('href')).toBe('https://www.instagram.com/p/DHYnmSYppVC/');
    expect(source.getAttribute('aria-label')).toBe('Open on Instagram');
    expect(source.style.bottom).toBe(`${SOURCE_BUTTON_BOTTOM.INSTAGRAM}px`);
    expect(el().querySelector('.progress')).toBeNull();
    // Instagram's messages (origin "null" in the sandbox) are never read
    fromFrame({ event: 'infoDelivery', info: { playerState: 1 } }, 'null');
    fromFrame({ event: 'infoDelivery', info: { playerState: 1 } }, 'https://www.instagram.com');
    expect(infos).toEqual([]);
  });

  it('asks the YouTube player to listen after it loaded, then sends the mute and the pending command', async () => {
    await render('xizCjjwdhIw', { muted: true });
    const out = posted();
    fixture.componentRef.setInput('command', { kind: 'pause', seq: 1 } satisfies ShortsCommand);
    await fixture.whenStable();
    expect(out.calls).toEqual([]); // not listening yet: kept for later
    frame().dispatchEvent(new Event('load'));
    expect(out.calls).toEqual([{ event: 'listening', id: 1, channel: 'widget' }]);
    expect(out.origins).toEqual([YT]);

    fromFrame({ event: 'onReady', info: null, channel: 'widget', id: 1 });
    expect(out.calls.slice(1)).toEqual([
      { event: 'command', func: 'mute', args: [], id: 1, channel: 'widget' },
      { event: 'command', func: 'pauseVideo', args: [], id: 1, channel: 'widget' },
    ]);
    expect(out.origins.every((o) => o === YT)).toBe(true);

    fixture.componentRef.setInput('command', { kind: 'restart', seq: 2 } satisfies ShortsCommand);
    fixture.componentRef.setInput('muted', false);
    await fixture.whenStable();
    expect(out.calls.slice(3).map((c) => (c as { func: string; args: unknown[] }).func)).toEqual(
      expect.arrayContaining(['seekTo', 'playVideo', 'unMute']),
    );
  });

  it('reports the state and progress and tells once when the video ended', async () => {
    await render('xizCjjwdhIw');
    posted();
    fromFrame({ event: 'infoDelivery', info: { playerState: 1, currentTime: 2, duration: 8 } });
    await fixture.whenStable();
    expect(infos.at(-1)).toEqual({ ready: true, state: 1, currentTime: 2, duration: 8 });
    expect((el().querySelector('.fill') as HTMLElement).style.width).toBe('25%');
    fromFrame({ event: 'infoDelivery', info: { playerState: 0, currentTime: 8 } });
    fromFrame({ event: 'infoDelivery', info: { playerState: 0, currentTime: 8 } });
    expect(ended).toBe(1);
  });

  it('ignores messages from another origin or another frame', async () => {
    await render('xizCjjwdhIw');
    posted();
    const message = { event: 'infoDelivery', info: { playerState: 0 } };
    fromFrame(message, 'https://www.youtube.com');
    fromFrame(message, 'https://evil.example');
    fromFrame(message, YT, window);
    fromFrame(message, YT, null);
    expect(infos).toEqual([]);
    expect(ended).toBe(0);
  });

  it('pauses YouTube when the source button is used', async () => {
    await render('xizCjjwdhIw');
    const out = posted();
    fromFrame({ event: 'onReady' });
    const source = el().querySelector('a.source') as HTMLAnchorElement;
    source.addEventListener('click', (e) => e.preventDefault()); // no navigation in the spec
    source.click();
    expect(out.calls.map((c) => (c as { func?: string }).func)).toContain('pauseVideo');
  });

  it('a new video is a new frame', async () => {
    await render('xizCjjwdhIw');
    const first = frame();
    fixture.componentRef.setInput('video', 'auQMz7wBCM0');
    await fixture.whenStable();
    expect(frame()).not.toBe(first);
    expect(frame().getAttribute('src')).toContain('/embed/auQMz7wBCM0?');
  });
});
