import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SimilarEntry } from '../../models/tmdb.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { SimilarEntriesComponent } from './similar-entries.component';

describe('SimilarEntriesComponent', () => {
  let fixture: ComponentFixture<SimilarEntriesComponent>;

  const lotr: SimilarEntry = { id: 'e1', type: 'MOVIE', title: 'The Lord of the Rings', year: 2001, watching: false, sameTmdbId: false };

  beforeEach(() => TestBed.configureTestingModule({ providers: [provideRouter([])] }));

  async function render(matches: SimilarEntry[], strong = false) {
    fixture = TestBed.createComponent(SimilarEntriesComponent);
    fixture.componentRef.setInput('matches', matches);
    fixture.componentRef.setInput('strong', strong);
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;

  it('lists the possible duplicates with type and year, linking to them', async () => {
    await render([lotr]);
    expect(el().textContent).toContain('You may already have this');
    expect(el().querySelector('[data-id=e1]')?.textContent).toContain('Movie · 2001');
    expect(el().querySelector('a.open-existing')?.getAttribute('href')).toBe('/entries/e1');
    expect(el().querySelector('.proceed')?.textContent).toContain('This is a new entry');
  });

  it('the TMDB-id warning is the stronger one and can be confirmed', async () => {
    await render([{ ...lotr, sameTmdbId: true }], true);
    expect(el().querySelector('.similar.strong')).not.toBeNull();
    expect(el().textContent).toContain('already have this TMDB title');
    let proceeded = false;
    fixture.componentInstance.proceed.subscribe(() => (proceeded = true));
    (el().querySelector('.proceed') as HTMLButtonElement).click();
    expect(proceeded).toBe(true);
  });

  it.runIf(FULL_BUILD)('shows the hidden icon only for full-mode matches that are hidden', async () => {
    await render([lotr]);
    expect(el().querySelector('.hidden-icon')).toBeNull();
    await render([{ ...lotr, hidden: true } as SimilarEntry]);
    expect(el().querySelector('.hidden-icon')).not.toBeNull();
  });
});
