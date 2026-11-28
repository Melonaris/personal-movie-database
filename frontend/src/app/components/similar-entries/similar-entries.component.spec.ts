import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SimilarEntry } from '../../models/tmdb.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { SimilarEntriesComponent } from './similar-entries.component';

describe('SimilarEntriesComponent', () => {
  let fixture: ComponentFixture<SimilarEntriesComponent>;

  const lotr: SimilarEntry = {
    id: 'e1',
    type: 'MOVIE',
    title: 'The Lord of the Rings',
    year: 2001,
    posterPath: '/lotr.jpg',
    watching: false,
    sameTmdbId: false,
  };

  beforeEach(() => TestBed.configureTestingModule({ providers: [provideRouter([])] }));

  async function render(matches: SimilarEntry[], strong = false) {
    fixture = TestBed.createComponent(SimilarEntriesComponent);
    fixture.componentRef.setInput('matches', matches);
    fixture.componentRef.setInput('strong', strong);
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;

  it('is a note (no live region of its own) listing each possible duplicate with a small poster, title, type and year', async () => {
    await render([lotr, { id: 'e2', type: 'SERIES', title: 'Rings', watching: false, sameTmdbId: false }]);
    const note = el().querySelector('.note')!;
    expect(note.hasAttribute('role')).toBe(false);
    expect(note.classList.contains('strong')).toBe(false);
    expect(note.textContent).toContain('You may already have this');
    const first = el().querySelector('[data-id=e1]')!;
    expect(first.querySelector('.title')?.textContent).toBe('The Lord of the Rings');
    expect(first.querySelector('.meta')?.textContent).toBe('Movie · 2001');
    expect(first.querySelector('app-poster')?.getAttribute('data-size')).toBe('thumb');
    expect(first.querySelector('img')?.getAttribute('src')).toBe('https://image.tmdb.org/t/p/w92/lotr.jpg');
    const second = el().querySelector('[data-id=e2]')!;
    expect(second.querySelector('.meta')?.textContent).toBe('Series');
    expect(second.querySelector('img')).toBeNull();
    expect(second.querySelector('.placeholder')).not.toBeNull();
  });

  it('"Open it" links to the existing entry and names it for screen readers', async () => {
    await render([lotr]);
    const open = el().querySelector('[data-id=e1] a.open-existing')!;
    expect(open.getAttribute('href')).toBe('/entries/e1');
    expect(open.textContent).toBe('Open it: The Lord of the Rings');
    expect(open.querySelector('.sr-only')?.textContent).toBe(': The Lord of the Rings');
  });

  describe('collection mode (step 28.10)', () => {
    const rings: SimilarEntry = { id: 'e2', type: 'SERIES', title: 'Rings', watching: false, sameTmdbId: false };
    const dune: SimilarEntry = { id: 'e3', type: 'MOVIE', title: 'Dune', watching: false, sameTmdbId: false };

    it('offers the action per match, "Already in" for one that is, nothing for one not offered', async () => {
      fixture = TestBed.createComponent(SimilarEntriesComponent);
      fixture.componentRef.setInput('matches', [lotr, rings, dune]);
      fixture.componentRef.setInput('actionLabel', 'Add it to Phase 1');
      fixture.componentRef.setInput('alreadyIn', ['e2']);
      fixture.componentRef.setInput('alreadyText', 'Already in Phase 1');
      fixture.componentRef.setInput('offered', ['e1', 'e2']);
      const added: string[] = [];
      fixture.componentInstance.added.subscribe((m) => added.push(m.id));
      fixture.detectChanges();
      await fixture.whenStable();
      const first = el().querySelector('[data-id=e1] button.add-to-collection') as HTMLButtonElement;
      expect(first.textContent?.trim()).toBe('Add it to Phase 1: The Lord of the Rings');
      expect(el().querySelector('[data-id=e2] button')).toBeNull();
      expect(el().querySelector('[data-id=e2] .already-in')?.textContent).toBe('Already in Phase 1');
      expect(el().querySelector('[data-id=e3] button')).toBeNull();
      expect(el().querySelector('[data-id=e3] .already-in')).toBeNull();
      first.click();
      expect(added).toEqual(['e1']);
    });

    it('in the strong warning too, beside "This is a new entry"', async () => {
      fixture = TestBed.createComponent(SimilarEntriesComponent);
      fixture.componentRef.setInput('matches', [{ ...lotr, sameTmdbId: true }]);
      fixture.componentRef.setInput('strong', true);
      fixture.componentRef.setInput('actionLabel', 'Add it to Phase 1');
      fixture.detectChanges();
      await fixture.whenStable();
      expect(el().querySelector('[data-id=e1] button.add-to-collection')).not.toBeNull();
      expect(el().querySelector('button.proceed')).not.toBeNull();
    });
  });

  it('the title note has no buttons of its own (the page\'s button reads "This is a new entry")', async () => {
    await render([lotr]);
    expect(el().querySelector('button')).toBeNull();
  });

  it('the TMDB-id warning names the title with year and status, and "This is a new entry" dismisses it', async () => {
    await render([{ ...lotr, sameTmdbId: true, status: 'WATCHED' }], true);
    expect(el().querySelector('.note.strong')).not.toBeNull();
    expect(el().querySelector('.same-title')?.textContent?.replace(/\s+/g, ' ').trim()).toBe(
      'You already have this TMDB title: The Lord of the Rings (2001, Watched)',
    );
    expect(el().querySelector('a.open-existing')?.getAttribute('href')).toBe('/entries/e1');
    const buttons = [...el().querySelectorAll('button')].map((b) => b.textContent?.trim());
    expect(buttons).toEqual(['This is a new entry']);
    let proceeded = false;
    fixture.componentInstance.proceed.subscribe(() => (proceeded = true));
    (el().querySelector('.proceed') as HTMLButtonElement).click();
    expect(proceeded).toBe(true);
  });

  it('the TMDB-id warning says Watchlist, Watching for a running watchthrough, and nothing without a status', async () => {
    const text = () => el().querySelector('.same-title')?.textContent?.replace(/\s+/g, ' ').trim();
    await render([{ ...lotr, sameTmdbId: true, status: 'WANT_TO_WATCH' }], true);
    expect(text()).toContain('(2001, Watchlist)');
    await render([{ ...lotr, sameTmdbId: true, status: 'WATCHED', watching: true }], true);
    expect(text()).toContain('(2001, Watching)');
    await render([{ ...lotr, sameTmdbId: true }], true);
    expect(text()).toContain('(2001)');
  });

  it.runIf(FULL_BUILD)('shows the hidden icon only for full-mode matches that are hidden', async () => {
    await render([lotr]);
    expect(el().querySelector('.hidden-icon')).toBeNull();
    await render([{ ...lotr, hidden: true } as SimilarEntry]);
    expect(el().querySelector('.hidden-icon')).not.toBeNull();
  });
});
