import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { TrailerService } from '../../services/trailer.service';

describe('TrailerDialogComponent', () => {
  let trailers: TrailerService;

  beforeEach(() => {
    TestBed.configureTestingModule({});
    trailers = TestBed.inject(TrailerService);
  });

  afterEach(() => TestBed.inject(MatDialog).closeAll());

  function frames(): HTMLIFrameElement[] {
    return Array.from(
      document.querySelectorAll<HTMLIFrameElement>('.cdk-overlay-container iframe'),
    );
  }

  async function settle(): Promise<void> {
    TestBed.tick();
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  }

  it('plays the key from the no-cookie embed origin in an iframe', async () => {
    const ref = trailers.open('dQw4w9WgXcQ');
    expect(ref).not.toBeNull();
    await settle();
    const [frame] = frames();
    expect(frame.getAttribute('src')).toBe(
      'https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ?autoplay=1&rel=0',
    );
    expect(frame.getAttribute('allow')).toContain('autoplay');
    expect(frame.hasAttribute('allowfullscreen')).toBe(true);
    expect(frame.getAttribute('referrerpolicy')).toBe('strict-origin-when-cross-origin');
    expect(frame.getAttribute('title')).toBe('Trailer');
  });

  it('names the overlay after the title it belongs to', async () => {
    trailers.open('dQw4w9WgXcQ', 'Heat');
    await settle();
    expect(document.querySelector('.cdk-overlay-container h2')?.textContent).toContain(
      'Trailer: Heat',
    );
    expect(frames()[0].getAttribute('title')).toBe('Trailer: Heat');
    expect(
      document.querySelector('.cdk-overlay-container [role=dialog]')?.getAttribute('aria-label'),
    ).toBe('Trailer: Heat');
  });

  it('closing removes the iframe, which stops playback', async () => {
    trailers.open('dQw4w9WgXcQ');
    await settle();
    expect(frames()).toHaveLength(1);
    document.querySelector<HTMLButtonElement>('.cdk-overlay-container .trailer-close')!.click();
    await settle();
    await new Promise((resolve) => setTimeout(resolve, 200));
    TestBed.tick();
    expect(frames()).toHaveLength(0);
  });

  it('plays a Dailymotion key from the Dailymotion player origin and closing removes the iframe (step 29)', async () => {
    expect(trailers.open('dailymotion:x8abc12', 'Heat')).not.toBeNull();
    await settle();
    expect(frames()).toHaveLength(1);
    const [frame] = frames();
    expect(frame.getAttribute('src')).toBe('https://geo.dailymotion.com/player.html?video=x8abc12');
    expect(frame.getAttribute('allow')).toContain('autoplay');
    expect(frame.hasAttribute('allowfullscreen')).toBe(true);
    expect(frame.getAttribute('title')).toBe('Trailer: Heat');
    document.querySelector<HTMLButtonElement>('.cdk-overlay-container .trailer-close')!.click();
    await settle();
    await new Promise((resolve) => setTimeout(resolve, 200));
    TestBed.tick();
    expect(frames()).toHaveLength(0);
  });

  it('opens nothing for anything but a key', () => {
    expect(trailers.open('https://www.youtube.com/watch?v=dQw4w9WgXcQ')).toBeNull();
    expect(trailers.open('javascript:alert(1)')).toBeNull();
    expect(trailers.open('x8abc12')).toBeNull();
    expect(trailers.open('dailymotion:')).toBeNull();
    expect(trailers.open('https://www.dailymotion.com/video/x8abc12')).toBeNull();
    expect(trailers.open(undefined)).toBeNull();
    expect(frames()).toHaveLength(0);
  });
});
