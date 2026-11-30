import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { MatDialog, MatDialogRef } from '@angular/material/dialog';
import { Subject } from 'rxjs';
import { SimilarMedia, TmdbValues } from '../../models/tmdb.model';
import {
  SimilarMediaOverlayComponent,
  SimilarMediaOverlayResult,
  similarMediaOverlayConfig,
  tmdbPageUrl,
} from './similar-media-overlay.component';

describe('SimilarMediaOverlayComponent', () => {
  let details: Subject<TmdbValues>;
  let ref: MatDialogRef<SimilarMediaOverlayComponent, SimilarMediaOverlayResult>;

  const theHeat: SimilarMedia = { tmdbId: 136795, type: 'MOVIE', title: 'The Heat', year: 2013, posterPath: '/heat.jpg' };
  const show: SimilarMedia = { tmdbId: 100088, type: 'SERIES', title: 'The Last of Us', year: 2023, entryId: 'e9' };

  afterEach(() => TestBed.inject(MatDialog).closeAll());

  async function settle(): Promise<void> {
    TestBed.tick();
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  }

  async function open(item: SimilarMedia): Promise<void> {
    details = new Subject<TmdbValues>();
    ref = TestBed.inject(MatDialog).open<SimilarMediaOverlayComponent, unknown, SimilarMediaOverlayResult>(
      SimilarMediaOverlayComponent,
      similarMediaOverlayConfig({ item, details }),
    );
    await settle();
  }

  const pane = () => document.querySelector('.cdk-overlay-pane.similar-overlay') as HTMLElement;
  const text = () => pane().textContent ?? '';
  const button = (label: string) =>
    Array.from(pane().querySelectorAll<HTMLElement>('button, a')).find((b) => b.textContent?.includes(label)) ?? null;

  it('opens at once with what the list has: poster, title, type and year, and "Loading details…"', async () => {
    await open(theHeat);
    expect(pane()).not.toBeNull();
    expect(pane().querySelector('h2')?.textContent).toContain('The Heat');
    expect(pane().querySelector('[role=dialog]')?.getAttribute('aria-labelledby')).toBe('similar-overlay-title');
    expect(pane().querySelector('app-poster img')?.getAttribute('src')).toContain('/heat.jpg');
    expect(pane().querySelector('.meta')?.textContent).toContain('Movie · 2013');
    expect(pane().querySelector('[role=status]')?.textContent).toContain('Loading details…');
  });

  it("fills in a movie's runtime, the genres as plain chips and the overview from the preview", async () => {
    await open(theHeat);
    details.next({
      type: 'MOVIE',
      tmdbId: 136795,
      runtimeMinutes: 169,
      genres: [
        { tmdbGenreId: 35, name: 'Comedy' },
        { tmdbGenreId: 80, name: 'Crime' },
      ],
      description: 'Two cops team up.',
    });
    await settle();
    expect(pane().querySelector('.meta')?.textContent).toContain('Movie · 2013 · 2 h 49 min');
    expect(Array.from(pane().querySelectorAll('.genre')).map((g) => g.textContent)).toEqual(['Comedy', 'Crime']);
    expect(pane().querySelector('.genres a')).toBeNull();
    expect(pane().querySelector('.overview')?.textContent).toBe('Two cops team up.');
    expect(text()).not.toContain('Loading details');
  });

  it("shows a series' seasons", async () => {
    await open(show);
    details.next({ type: 'SERIES', tmdbId: 100088, seasons: [{ seasonNumber: 1, episodeCount: 9 }, { seasonNumber: 2, episodeCount: 7 }] });
    await settle();
    expect(pane().querySelector('.meta')?.textContent).toContain('Series · 2023 · 2 seasons · 16 episodes');
  });

  it('shows an error line when the preview fails, and the buttons keep working', async () => {
    await open(theHeat);
    details.error(new HttpErrorResponse({ status: 503, error: { errors: { tmdb: 'TMDB is not configured.' } } }));
    await settle();
    expect(pane().querySelector('.error')?.textContent).toContain('TMDB is not configured.');
    expect(pane().querySelector('.error')?.getAttribute('role')).toBe('alert');
    expect(text()).not.toContain('Loading details');
    let result: SimilarMediaOverlayResult | 'none' = 'none';
    ref.beforeClosed().subscribe((r) => (result = r));
    button('Add to library')!.click();
    await settle();
    expect(result).toBe('add');
  });

  it('links to the title on TMDB in a new tab, without a referrer', async () => {
    await open(theHeat);
    const link = button('Open on TMDB') as HTMLAnchorElement;
    expect(link.tagName).toBe('A');
    expect(link.getAttribute('href')).toBe('https://www.themoviedb.org/movie/136795');
    expect(link.getAttribute('target')).toBe('_blank');
    expect(link.getAttribute('rel')).toBe('noopener noreferrer');
    expect(link.querySelector('mat-icon')?.textContent).toContain('open_in_new');
    expect(tmdbPageUrl('SERIES', 100088)).toBe('https://www.themoviedb.org/tv/100088');
  });

  it('offers Add to library for a title not in the library, closing with "add"', async () => {
    await open(theHeat);
    expect(button('Open in library')).toBeNull();
    let result: SimilarMediaOverlayResult | 'none' = 'none';
    ref.beforeClosed().subscribe((r) => (result = r));
    button('Add to library')!.click();
    await settle();
    expect(result).toBe('add');
  });

  it('offers Open in library for a title in the library, closing with "open"', async () => {
    await open(show);
    expect(button('Add to library')).toBeNull();
    let result: SimilarMediaOverlayResult | 'none' = 'none';
    ref.beforeClosed().subscribe((r) => (result = r));
    button('Open in library')!.click();
    await settle();
    expect(result).toBe('open');
  });

  it('the close button closes it with nothing', async () => {
    await open(theHeat);
    let result: SimilarMediaOverlayResult | 'none' = 'none';
    ref.beforeClosed().subscribe((r) => (result = r));
    (pane().querySelector('button.dialog-close') as HTMLButtonElement).click();
    await settle();
    expect(result).toBeUndefined();
  });

  it('is full screen at phone width (the panel class of the add dialog rule)', () => {
    const config = similarMediaOverlayConfig({ item: theHeat, details: new Subject<TmdbValues>() });
    expect(config.panelClass).toBe('similar-overlay');
    expect(config.restoreFocus).toBe(true);
  });
});
