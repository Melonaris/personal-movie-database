import { ComponentFixture, TestBed } from '@angular/core/testing';
import { PlayerInfo } from '../../utils/youtube-player';
import { ShortsCommand, ShortsPlayerComponent } from './shorts-player.component';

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

  it('frames a YouTube short from the no-cookie origin without cookies and draws nothing of its own on it', async () => {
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
    // no source button (removed in step 30.12): the box holds the frame only, no link or button
    expect(el().querySelector('.box')!.children.length).toBe(1);
    expect(el().querySelector('a, button')).toBeNull();
    expect(el().querySelector('.progress')).not.toBeNull();
  });

  it('frames nothing for a value that is no YouTube key', async () => {
    await render('dailymotion:x8abc12');
    expect(frame()).toBeNull();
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
      { event: 'command', func: 'setVolume', args: [100], id: 1, channel: 'widget' },
      { event: 'command', func: 'mute', args: [], id: 1, channel: 'widget' },
      { event: 'command', func: 'pauseVideo', args: [], id: 1, channel: 'widget' },
    ]);
    expect(out.origins.every((o) => o === YT)).toBe(true);

    fixture.componentRef.setInput('command', { kind: 'restart', seq: 2 } satisfies ShortsCommand);
    fixture.componentRef.setInput('muted', false);
    await fixture.whenStable();
    expect(out.calls.slice(4).map((c) => (c as { func: string; args: unknown[] }).func)).toEqual(
      expect.arrayContaining(['seekTo', 'playVideo', 'unMute']),
    );
  });

  it('reports the state and progress and tells once when the video ended', async () => {
    await render('xizCjjwdhIw', { muted: true });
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

  it('sends the volume, and a new volume does not end a mute', async () => {
    await render('xizCjjwdhIw', { volume: 40 });
    const out = posted();
    fromFrame({ event: 'onReady', info: null });
    const sent = () => out.calls.map((c) => [(c as { func: string }).func, (c as { args: unknown[] }).args]);
    expect(sent()).toEqual([
      ['setVolume', [40]],
      ['unMute', []],
    ]);
    fixture.componentRef.setInput('muted', true);
    await fixture.whenStable();
    out.calls.length = 0;
    fixture.componentRef.setInput('volume', 60);
    await fixture.whenStable();
    expect(sent()).toEqual([
      ['setVolume', [60]],
      ['mute', []],
    ]);
  });

  it('drops a new player\'s old report of the mute, and tells a change the player made itself', async () => {
    await render('xizCjjwdhIw', { muted: true });
    posted();
    // not muted yet: the app's mute is on its way
    fromFrame({ event: 'initialDelivery', info: { muted: false } });
    expect(infos.at(-1)).toEqual({ ready: true });
    fromFrame({ event: 'infoDelivery', info: { muted: true } });
    expect(infos.at(-1)).toEqual({ ready: true, muted: true });
    // after it did as asked, a change is its own
    fromFrame({ event: 'infoDelivery', info: { muted: false } });
    expect(infos.at(-1)).toEqual({ ready: true, muted: false });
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

  it('a new video is a new frame', async () => {
    await render('xizCjjwdhIw');
    const first = frame();
    fixture.componentRef.setInput('video', 'auQMz7wBCM0');
    await fixture.whenStable();
    expect(frame()).not.toBe(first);
    expect(frame().getAttribute('src')).toContain('/embed/auQMz7wBCM0?');
  });
});
