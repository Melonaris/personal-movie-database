import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ImportPreview } from '../../models/backup.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { ImportPage } from './import.page';

describe('ImportPage', () => {
  let fixture: ComponentFixture<ImportPage>;
  let http: HttpTestingController;
  const el = () => fixture.nativeElement as HTMLElement;
  const q = <T extends Element>(selector: string) => el().querySelector(selector) as T;

  const preview: ImportPreview = {
    entries: 3,
    movies: 2,
    series: 1,
    watchEvents: 4,
    watchthroughs: 1,
    collections: 0,
    duplicates: [
      {
        index: 1,
        title: 'Heat',
        matches: [{ id: 'abc', type: 'MOVIE', title: 'Heat', year: 1995, watching: false, sameTmdbId: true }],
      },
    ],
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [ImportPage],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ImportPage);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  async function choose(name: string, text: string) {
    const input = q<HTMLInputElement>('input[type=file]');
    const file = new File([text], name, { type: 'application/json' });
    Object.defineProperty(file, 'text', { value: () => Promise.resolve(text) });
    Object.defineProperty(input, 'files', { value: { item: () => file }, configurable: true });
    input.dispatchEvent(new Event('change'));
    await fixture.whenStable();
    fixture.detectChanges();
  }

  const FILE = '{"version":1,"entries":[{"title":"A"},{"title":"Heat"},{"title":"B"}]}';

  it('rejects a file that is not an export file without calling the backend', async () => {
    await choose('x.json', 'not json');
    expect(q('.error').textContent).toContain('not valid JSON');
    expect(q('.preview')).toBeNull();
  });

  it('shows the counts and the duplicates, ticked to be skipped', async () => {
    await choose('export.json', FILE);
    const req = http.expectOne('/api/import/preview');
    expect(req.request.body).toEqual({ version: 1, entries: [{ title: 'A' }, { title: 'Heat' }, { title: 'B' }] });
    req.flush(preview);
    fixture.detectChanges();
    expect(q('.counts').textContent).toContain('3 entries (2 movies, 1 series)');
    expect(q('.counts').textContent).toContain('4 viewings, 1 watchthroughs');
    expect(q('.duplicate .matches').textContent).toContain('Heat');
    expect(q('.duplicate .matches').textContent).toContain('same TMDB id');
    expect(q('.duplicates mat-checkbox').classList).toContain('mat-mdc-checkbox-checked');
    expect(q('.confirm').textContent).toContain('Import 2 entries');
    expect(q('.hidden-icon')).toBeNull();
  });

  it('names the collections the import creates (step 28)', async () => {
    await choose('export.json', FILE);
    http.expectOne('/api/import/preview').flush({ ...preview, collections: 2 });
    fixture.detectChanges();
    expect(q('.counts').textContent).toContain('1 watchthroughs, 2 collections.');
  });

  it('imports with the skipped positions and shows the result', async () => {
    await choose('export.json', FILE);
    http.expectOne('/api/import/preview').flush(preview);
    fixture.detectChanges();
    q<HTMLButtonElement>('button.confirm').click();
    const req = http.expectOne('/api/import');
    expect(req.request.body).toEqual({
      version: 1,
      entries: [{ title: 'A' }, { title: 'Heat' }, { title: 'B' }],
      skip: [1],
    });
    req.flush({ imported: 2, skipped: 1 });
    fixture.detectChanges();
    expect(q('.done').textContent).toContain('Imported 2 entries, skipped 1');
    expect(q('.preview')).toBeNull();
  });

  it('lets the user import a duplicate anyway', async () => {
    await choose('export.json', FILE);
    http.expectOne('/api/import/preview').flush(preview);
    fixture.detectChanges();
    fixture.componentInstance.toggleSkip(1, false);
    fixture.detectChanges();
    expect(q('.confirm').textContent).toContain('Import 3 entries');
    q<HTMLButtonElement>('button.confirm').click();
    const req = http.expectOne('/api/import');
    expect(req.request.body.skip).toEqual([]);
    req.flush({ imported: 3, skipped: 0 });
  });

  it('shows what the backend rejected and imports nothing', async () => {
    await choose('export.json', FILE);
    http
      .expectOne('/api/import/preview')
      .flush({ errors: { 'entries[0].title': 'Title is required' } }, { status: 400, statusText: 'Bad Request' });
    fixture.detectChanges();
    expect(q('.error').textContent).toContain('Title is required');
    expect(q('.preview')).toBeNull();
  });

  it('cancels back to the file choice', async () => {
    await choose('export.json', FILE);
    http.expectOne('/api/import/preview').flush(preview);
    fixture.detectChanges();
    q<HTMLButtonElement>('button.cancel').click();
    fixture.detectChanges();
    expect(q('.preview')).toBeNull();
    expect(q('button.choose')).not.toBeNull();
  });

  it.runIf(FULL_BUILD)('shows a hidden icon on a duplicate match only when the response carries the flag (full mode)', async () => {
    await choose('export.json', FILE);
    http.expectOne('/api/import/preview').flush({
      ...preview,
      duplicates: [{ index: 1, title: 'Heat', matches: [{ ...preview.duplicates[0].matches[0], hidden: true }] }],
    });
    fixture.detectChanges();
    expect(q('.duplicate .hidden-icon')).not.toBeNull();
  });
});
