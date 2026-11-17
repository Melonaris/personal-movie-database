import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { TmdbDiffComponent } from '../../components/tmdb-diff/tmdb-diff.component';
import { TmdbDiff } from '../../models/tmdb.model';
import { normalEntry } from '../../testing/test-entries';
import { TMDB_FIELDS } from '../../testing/test-tmdb';
import { RefreshPage } from './refresh.page';

describe('RefreshPage', () => {
  let fixture: ComponentFixture<RefreshPage>;
  let http: HttpTestingController;

  const diff: TmdbDiff = {
    entryId: 'e1',
    tmdbId: 949,
    differing: ['runtimeMinutes'],
    current: { type: 'MOVIE', tmdbId: 949, runtimeMinutes: 160 },
    tmdb: { type: 'MOVIE', tmdbId: 949, runtimeMinutes: 170 },
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [RefreshPage],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: ActivatedRoute, useValue: { snapshot: { paramMap: convertToParamMap({ id: 'e1' }) } } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function render() {
    fixture = TestBed.createComponent(RefreshPage);
    fixture.detectChanges();
    http.expectOne('/api/fields').flush(TMDB_FIELDS);
    http.expectOne('/api/entries/e1').flush({ ...normalEntry('e1', 'Heat'), tmdbId: 949, runtimeMinutes: 160 });
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const stable = async () => {
    fixture.detectChanges();
    await fixture.whenStable();
  };

  it('loads the comparison and saves the ticked values with a normal PATCH', async () => {
    await render();
    http.expectOne('/api/entries/e1/tmdb-diff').flush(diff);
    await stable();
    expect(el().querySelector('.attribution')?.textContent).toContain('TMDB');
    const table = fixture.debugElement.query((d) => d.componentInstance instanceof TmdbDiffComponent)
      .componentInstance as TmdbDiffComponent;
    table.toggle('runtimeMinutes', true);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    table.submit();
    const patch = http.expectOne('/api/entries/e1');
    expect(patch.request.method).toBe('PATCH');
    expect(patch.request.body).toEqual({ runtimeMinutes: 170 });
    patch.flush(normalEntry('e1', 'Heat'));
    expect(navigate).toHaveBeenCalledWith(['/entries', 'e1']);
  });

  it('shows the TMDB message when TMDB is not configured', async () => {
    await render();
    http
      .expectOne('/api/entries/e1/tmdb-diff')
      .flush({ errors: { tmdb: 'TMDB is not configured (no API key). Add the entry by hand.' } }, { status: 503, statusText: 'x' });
    await stable();
    expect(el().querySelector('.error')?.textContent).toContain('not configured');
  });

  it('a hidden or missing entry is just not found', async () => {
    fixture = TestBed.createComponent(RefreshPage);
    fixture.detectChanges();
    http.expectOne('/api/fields').flush(TMDB_FIELDS);
    http.expectOne('/api/entries/e1').flush(null, { status: 404, statusText: 'Not Found' });
    await stable();
    expect(el().textContent).toContain('Not found');
    expect(el().textContent).not.toMatch(/hidden/i);
  });
});
