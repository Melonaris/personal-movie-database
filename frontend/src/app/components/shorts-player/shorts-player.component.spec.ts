import { ComponentFixture, TestBed } from '@angular/core/testing';
import { PlayerInfo } from '../../utils/youtube-player';
import { SOURCE_BUTTON_BOTTOM, SOURCE_HIDE_MS, ShortsCommand, ShortsPlayerComponent } from './shorts-player.component';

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
      `${YT}/embed/xizCjjwdhIw?autoplay=1&controls=0&enablejsapi=1&fs=0&iv_load_policy=3&playsinline=1&rel=0` +
        `&origin=${encodeURIComponent(location.origin)}`,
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
    expect(source.style.bottom).toBe(`${SOURCE_BUTTON_BOTTOM}px`);
    expect(el().querySelector('.progress')).not.toBeNull();
  });

  it('frames nothing for a value that is no YouTube key', async () => {
    await render('dailymotion:x8abc12');
    expect(frame()).toBeNull();
    expect(el().querySelector('a.source')).toBeNull();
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
    fromFrame({ event: 'infoDelivery', info: { playerState: 1, currentTime: 2, duration: 8, muted: true } });
    await fixture.whenStable();
    expect(infos.at(-1)).toEqual({ ready: true, state: 1, currentTime: 2, duration: 8, muted: true });
    expect((el().querySelector('.fill') as HTMLElement).style.width).toBe('25%');
    fromFrame({ event: 'infoDelivery', info: { playerState: 0, currentTime: 8 } });
    fromFrame({ event: 'infoDelivery', info: { playerState: 0, currentTime: 8 } });
    expect(ended).toBe(1);
    // a new state after the end, then the end again (repeat): told again
    fromFrame({ event: 'infoDelivery', info: { playerState: 1 } });
    fromFrame({ event: 'infoDelivery', info: { playerState: 0 } });
    expect(ended).toBe(2);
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

  describe('the source button fades while the video plays', () => {
    afterEach(() => vi.useRealTimers());

    const source = () => el().querySelector('a.source') as HTMLAnchorElement;
    function state(s: number) {
      fromFrame({ event: 'infoDelivery', info: { playerState: s } });
      fixture.detectChanges();
    }
    function later(ms: number) {
      vi.advanceTimersByTime(ms);
      fixture.detectChanges();
    }

    it('fades 3 s after playing starts and comes back when paused or ended', async () => {
      await render('xizCjjwdhIw');
      vi.useFakeTimers();
      posted();
      expect(source().classList).not.toContain('faded');
      state(1);
      later(SOURCE_HIDE_MS - 100);
      expect(source().classList).not.toContain('faded');
      later(100);
      expect(source().classList).toContain('faded');
      // still in the page and focusable (the keyboard focus shows it, CSS)
      expect(source().getAttribute('tabindex')).toBeNull();
      state(2);
      expect(source().classList).not.toContain('faded');
      state(1);
      later(SOURCE_HIDE_MS);
      expect(source().classList).toContain('faded');
      state(0);
      expect(source().classList).not.toContain('faded');
      later(SOURCE_HIDE_MS * 2);
      expect(source().classList).not.toContain('faded');
    });

    it('comes back when the pointer enters the player and fades again while it plays; buffering changes nothing', async () => {
      await render('xizCjjwdhIw');
      vi.useFakeTimers();
      posted();
      state(1);
      later(SOURCE_HIDE_MS);
      expect(source().classList).toContain('faded');
      state(3);
      state(1);
      expect(source().classList).toContain('faded');
      el().querySelector('.box')!.dispatchEvent(new Event('pointerenter'));
      fixture.detectChanges();
      expect(source().classList).not.toContain('faded');
      later(SOURCE_HIDE_MS);
      expect(source().classList).toContain('faded');
    });

    it('a paused video keeps it when the pointer enters; a new video shows it again', async () => {
      await render('xizCjjwdhIw');
      vi.useFakeTimers();
      posted();
      state(2);
      el().querySelector('.box')!.dispatchEvent(new Event('pointerenter'));
      later(SOURCE_HIDE_MS * 2);
      expect(source().classList).not.toContain('faded');
      state(1);
      later(SOURCE_HIDE_MS);
      expect(source().classList).toContain('faded');
      fixture.componentRef.setInput('video', 'auQMz7wBCM0');
      fixture.detectChanges();
      expect(source().classList).not.toContain('faded');
    });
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
