import { ComponentFixture, TestBed } from '@angular/core/testing';
import { posterInitials, posterTone } from '../../utils/poster-placeholder';
import { PosterComponent, PosterSize } from './poster.component';

describe('PosterComponent', () => {
  let fixture: ComponentFixture<PosterComponent>;

  async function create(inputs: { path?: string | null; title?: string; size?: PosterSize }) {
    fixture = TestBed.createComponent(PosterComponent);
    for (const [name, value] of Object.entries(inputs)) fixture.componentRef.setInput(name, value);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const img = () => el().querySelector('img');
  const placeholder = () => el().querySelector<HTMLElement>('.placeholder');

  it('shows the TMDB image for a poster path, decorative', async () => {
    await create({ path: '/abc.jpg', title: 'Heat', size: 'row' });
    expect(img()?.getAttribute('src')).toBe('https://image.tmdb.org/t/p/w92/abc.jpg');
    expect(img()?.getAttribute('alt')).toBe('');
    expect(placeholder()).toBeNull();
  });

  it('loads a larger image for the larger sizes', async () => {
    await create({ path: '/abc.jpg', title: 'Heat', size: 'card' });
    expect(img()?.getAttribute('src')).toBe('https://image.tmdb.org/t/p/w342/abc.jpg');
    fixture.componentRef.setInput('size', 'thumb');
    await fixture.whenStable();
    expect(img()?.getAttribute('src')).toBe('https://image.tmdb.org/t/p/w92/abc.jpg');
  });

  it('shows the placeholder with the initials and the colour pair of the title without a poster path', async () => {
    for (const path of [null, undefined, '']) {
      await create({ path, title: 'The Wire' });
      expect(img()).toBeNull();
      expect(placeholder()?.textContent?.trim()).toBe(posterInitials('The Wire'));
      expect(placeholder()?.textContent?.trim()).toBe('TW');
      expect(placeholder()?.classList).toContain(`tone-${posterTone('The Wire')}`);
      expect(placeholder()?.getAttribute('aria-hidden')).toBe('true');
    }
  });

  it('gives the same title the same placeholder every time', async () => {
    await create({ title: 'Alien' });
    const first = placeholder()?.className;
    await create({ title: '  ALIEN ' });
    expect(placeholder()?.className).toBe(first);
  });

  it('falls back to the placeholder when the image fails, and tries again for another path', async () => {
    await create({ path: '/broken.jpg', title: 'Heat' });
    img()!.dispatchEvent(new Event('error'));
    await fixture.whenStable();
    expect(img()).toBeNull();
    expect(placeholder()?.textContent?.trim()).toBe('H');

    fixture.componentRef.setInput('path', '/other.jpg');
    await fixture.whenStable();
    expect(img()?.getAttribute('src')).toBe('https://image.tmdb.org/t/p/w92/other.jpg');
  });

  it('the entry page size loads the larger image', async () => {
    await create({ path: '/abc.jpg', title: 'Heat', size: 'page' });
    expect(el().dataset['size']).toBe('page');
    expect(img()?.getAttribute('src')).toBe('https://image.tmdb.org/t/p/w342/abc.jpg');
  });

  it('carries its size on the host', async () => {
    await create({ title: 'Heat', size: 'preview' });
    expect(el().dataset['size']).toBe('preview');
  });
});
