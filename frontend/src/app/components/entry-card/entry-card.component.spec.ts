import { TestBed } from '@angular/core/testing';
import { EntryCardComponent } from './entry-card.component';

describe('EntryCardComponent', () => {
  it('shows title, facts, labels and the poster', async () => {
    const fixture = TestBed.createComponent(EntryCardComponent);
    fixture.componentRef.setInput('card', {
      type: 'SERIES',
      title: 'Breaking Bad',
      year: 2008,
      seasons: '5 seasons · 62 episodes',
      airing: 'Ended',
      composer: 'Dave Porter',
      status: 'Want to watch',
      genres: ['Drama'],
      tags: ['comfort watch'],
      posterPath: '/bb.jpg',
      description: 'A teacher turns to crime.',
    });
    fixture.detectChanges();
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('.title')?.textContent).toContain('Breaking Bad');
    expect(el.querySelector('.facts')?.textContent).toBe('Series · 2008 · 5 seasons · 62 episodes · Ended · Want to watch');
    expect(el.querySelector('.composer')?.textContent).toBe('Music: Dave Porter');
    expect(el.querySelector('.genre')?.textContent).toBe('Drama');
    expect(el.querySelector('.tag')?.textContent).toBe('comfort watch');
    expect(el.querySelector('img')?.getAttribute('src')).toBe('https://image.tmdb.org/t/p/w154/bb.jpg');
  });

  it('works without a poster or a title', async () => {
    const fixture = TestBed.createComponent(EntryCardComponent);
    fixture.componentRef.setInput('card', { type: 'MOVIE', title: '', genres: [], tags: [] });
    fixture.detectChanges();
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('img')).toBeNull();
    expect(el.querySelector('.title')?.textContent).toContain('Untitled');
  });
});
