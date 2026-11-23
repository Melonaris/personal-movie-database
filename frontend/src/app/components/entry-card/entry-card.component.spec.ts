import { TestBed } from '@angular/core/testing';
import { EntryCard, EntryCardComponent } from './entry-card.component';

describe('EntryCardComponent', () => {
  async function render(card: EntryCard) {
    const fixture = TestBed.createComponent(EntryCardComponent);
    fixture.componentRef.setInput('card', card);
    fixture.detectChanges();
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it('shows the poster with the pill and the rating, title, type and year, genres', async () => {
    const el = await render({
      type: 'SERIES',
      title: 'Breaking Bad',
      year: 2008,
      pill: 'watched',
      rating: '9',
      castCount: 0,
      genres: ['Drama', 'Crime'],
      posterPath: '/bb.jpg',
    });
    expect(el.querySelector('.title')?.textContent).toBe('Breaking Bad');
    expect(el.querySelector('.meta')?.textContent).toBe('Series · 2008');
    expect(el.querySelector('app-poster')?.getAttribute('data-size')).toBe('preview');
    expect(el.querySelector('.cover app-status-pill')?.textContent?.trim()).toBe('Watched');
    expect(el.querySelector('.cover .rating')?.textContent).toContain('9');
    expect([...el.querySelectorAll('.genre')].map((g) => g.textContent)).toEqual(['Drama', 'Crime']);
    expect(el.querySelector('img')?.getAttribute('src')).toContain('/bb.jpg');
  });

  it('works without a poster, a title, a pill or a rating', async () => {
    const el = await render({ type: 'MOVIE', title: '', castCount: 0, genres: [] });
    expect(el.querySelector('img')).toBeNull();
    expect(el.querySelector('.title')?.textContent).toBe('Untitled');
    expect(el.querySelector('.meta')?.textContent).toBe('Movie');
    expect(el.querySelector('app-status-pill, .rating, .genres')).toBeNull();
  });
});
