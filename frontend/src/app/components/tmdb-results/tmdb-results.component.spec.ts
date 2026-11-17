import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TmdbSearchResult } from '../../models/tmdb.model';
import { HEAT_RESULT } from '../../testing/test-tmdb';
import { TmdbResultsComponent } from './tmdb-results.component';

describe('TmdbResultsComponent', () => {
  let fixture: ComponentFixture<TmdbResultsComponent>;

  async function render(results: TmdbSearchResult[]) {
    fixture = TestBed.createComponent(TmdbResultsComponent);
    fixture.componentRef.setInput('results', results);
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;

  it('shows title, year, overview and poster, and emits the picked result', async () => {
    await render([HEAT_RESULT, { tmdbId: 2, type: 'MOVIE', title: 'Heat 2' }]);
    const first = el().querySelector('[data-tmdb-id="949"]')!;
    expect(first.textContent).toContain('Heat');
    expect(first.textContent).toContain('(1995)');
    expect(first.textContent).toContain('A crime saga.');
    expect(first.querySelector('img')?.getAttribute('src')).toBe('https://image.tmdb.org/t/p/w92/heat.jpg');
    expect(el().querySelector('[data-tmdb-id="2"] img')).toBeNull();
    let picked: TmdbSearchResult | undefined;
    fixture.componentInstance.picked.subscribe((r) => (picked = r));
    (first.querySelector('.pick') as HTMLButtonElement).click();
    expect(picked).toEqual(HEAT_RESULT);
  });

  it('says so when TMDB found nothing', async () => {
    await render([]);
    expect(el().textContent).toContain('TMDB found nothing');
  });
});
