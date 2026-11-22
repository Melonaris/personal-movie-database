import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialogRef } from '@angular/material/dialog';
import { Router, provideRouter } from '@angular/router';
import { EntryFormComponent } from '../../components/entry-form/entry-form.component';
import { TmdbPreviewComponent } from '../../components/tmdb-preview/tmdb-preview.component';
import { FieldDef } from '../../models/field.model';
import { TmdbValues } from '../../models/tmdb.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { FULL_FIELDS, HIDDEN_FIELD, NORMAL_FIELDS, normalEntry } from '../../testing/test-entries';
import { HEAT_PREVIEW, HEAT_RESULT, TMDB_FIELDS } from '../../testing/test-tmdb';
import { known } from '../../utils/field-values';
import { AddPage } from './add.page';

describe('AddPage', () => {
  let fixture: ComponentFixture<AddPage>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [AddPage],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function render(fields: FieldDef[] = TMDB_FIELDS) {
    fixture = TestBed.createComponent(AddPage);
    fixture.detectChanges();
    http.expectOne('/api/fields').flush(fields);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const page = () => fixture.componentInstance;
  const stable = async () => {
    fixture.detectChanges();
    await fixture.whenStable();
  };
  const component = <T>(type: new (...args: never[]) => T): T =>
    fixture.debugElement.query((d) => d.componentInstance instanceof type)?.componentInstance as T;

  function expectSimilar(params: Record<string, string>) {
    return http.expectOne(
      (r) => r.url === '/api/entries/similar' && Object.entries(params).every(([k, v]) => r.params.get(k) === v),
    );
  }

  /** Title check with no duplicates → TMDB search → pick Heat → TMDB id check clean → preview (with this answer). */
  async function toPreview(preview: TmdbValues = HEAT_PREVIEW) {
    page().setTitle('Heat');
    page().checkTitle();
    expectSimilar({ title: 'Heat', type: 'MOVIE' }).flush([]);
    const search = http.expectOne((r) => r.url === '/api/tmdb/search');
    expect(search.request.params.get('query')).toBe('Heat');
    expect(search.request.params.get('type')).toBe('MOVIE');
    search.flush([HEAT_RESULT]);
    await stable();
    expect(page().step()).toBe('search');
    expect(el().querySelector('[data-tmdb-id="949"]')).not.toBeNull();
    page().pick(HEAT_RESULT);
    expectSimilar({ type: 'MOVIE', tmdbId: '949' }).flush([]);
    http.expectOne((r) => r.url === '/api/tmdb/preview' && r.params.get('tmdbId') === '949').flush(preview);
    await stable();
  }

  it('walks title check, TMDB search, TMDB id check and preview, then creates the entry', async () => {
    await render();
    await toPreview();
    expect(page().step()).toBe('preview');
    expect(el().querySelector('.attribution')?.textContent).toContain('not endorsed or certified by TMDB');
    const preview = component(TmdbPreviewComponent);
    preview.setOwn('status', known('WATCHED'));
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    expect(preview.submit()).toBe(true);
    const create = http.expectOne('/api/entries');
    expect(create.request.method).toBe('POST');
    expect(create.request.body).toMatchObject({ type: 'MOVIE', title: 'Heat', tmdbId: 949, status: 'WATCHED' });
    create.flush(normalEntry('e1', 'Heat'));
    expect(navigate).toHaveBeenCalledWith(['/entries', 'e1']);
  });

  describe('as the content of a dialog (step 17)', () => {
    const ref = { close: vi.fn() };

    beforeEach(() => {
      ref.close.mockClear();
      TestBed.resetTestingModule();
      TestBed.configureTestingModule({
        imports: [AddPage],
        providers: [
          provideRouter([]),
          provideHttpClient(),
          provideHttpClientTesting(),
          { provide: MatDialogRef, useValue: ref },
        ],
      });
      http = TestBed.inject(HttpTestingController);
    });

    it('saving closes the dialog with the new entry\'s id instead of navigating itself', async () => {
      await render(NORMAL_FIELDS);
      page().skipTmdb();
      await stable();
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      page().create({ type: 'MOVIE', title: 'Heat' });
      http.expectOne('/api/entries').flush(normalEntry('e1', 'Heat'));
      expect(ref.close).toHaveBeenCalledWith({ entryId: 'e1' });
      expect(navigate).not.toHaveBeenCalled();
    });

    it('Cancel and the close button close it without a result', async () => {
      await render(NORMAL_FIELDS);
      (el().querySelector('.add-close') as HTMLButtonElement).click();
      expect(ref.close).toHaveBeenCalledWith();
      page().skipTmdb();
      await stable();
      page().back();
      expect(ref.close).toHaveBeenCalledTimes(2);
    });
  });

  it('warns about similar titles; "This is a new entry" goes on to TMDB', async () => {
    await render();
    page().setTitle('lord of the ring');
    page().checkTitle();
    expectSimilar({ title: 'lord of the ring' }).flush([
      { id: 'x', type: 'MOVIE', title: 'The Lord of the Rings', year: 2001, watching: false, sameTmdbId: false },
    ]);
    await stable();
    expect(page().step()).toBe('title');
    expect(el().querySelector('app-similar-entries')?.textContent).toContain('The Lord of the Rings');
    (el().querySelector('app-similar-entries .proceed') as HTMLButtonElement).click();
    http.expectOne((r) => r.url === '/api/tmdb/search').flush([]);
    await stable();
    expect(page().step()).toBe('search');
    expect(el().textContent).toContain('TMDB found nothing');
  });

  it('shows the stronger warning when the TMDB id is already in the library, and can go on', async () => {
    await render();
    page().setTitle('Heat');
    page().checkTitle();
    expectSimilar({ title: 'Heat' }).flush([]);
    http.expectOne((r) => r.url === '/api/tmdb/search').flush([HEAT_RESULT]);
    page().pick(HEAT_RESULT);
    expectSimilar({ tmdbId: '949' }).flush([{ id: 'e9', type: 'MOVIE', title: 'Heat', year: 1995, watching: false, sameTmdbId: true }]);
    await stable();
    expect(page().step()).toBe('tmdbCheck');
    expect(el().querySelector('.similar.strong')).not.toBeNull();
    page().confirmTmdbDuplicate();
    http.expectOne((r) => r.url === '/api/tmdb/preview').flush(HEAT_PREVIEW);
    await stable();
    expect(page().step()).toBe('preview');
  });

  it('without a TMDB key it shows the message and offers manual entry with the title filled in', async () => {
    await render(NORMAL_FIELDS);
    page().setTitle('Heat');
    page().checkTitle();
    expectSimilar({ title: 'Heat' }).flush([]);
    http
      .expectOne((r) => r.url === '/api/tmdb/search')
      .flush(
        { errors: { tmdb: 'TMDB is not configured (no API key). Add the entry by hand.' } },
        { status: 503, statusText: 'Service Unavailable' },
      );
    await stable();
    expect(el().querySelector('.tmdb-error')?.textContent).toContain('not configured');
    (el().querySelector('.tmdb-error + .actions .skip') as HTMLButtonElement).click();
    await stable();
    expect(page().step()).toBe('manual');
    expect(component(EntryFormComponent)).toBeTruthy();
    const title = el().querySelector('[data-field=title] input') as HTMLInputElement;
    expect(title.value).toBe('Heat');
  });

  it('"Skip TMDB" opens the manual form, which posts a normal create', async () => {
    await render(NORMAL_FIELDS);
    page().skipTmdb();
    await stable();
    expect(el().querySelector('[data-field=title]')).not.toBeNull();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    page().create({ type: 'MOVIE', title: 'Heat' });
    const req = http.expectOne('/api/entries');
    expect(req.request.body).toEqual({ type: 'MOVIE', title: 'Heat' });
    req.flush(normalEntry('e1', 'Heat'));
    expect(navigate).toHaveBeenCalledWith(['/entries', 'e1']);
  });

  it('shows the field errors of a 400 on the manual form', async () => {
    await render(NORMAL_FIELDS);
    page().skipTmdb();
    await stable();
    page().create({ type: 'MOVIE' });
    http.expectOne('/api/entries').flush({ errors: { title: 'Title is required' } }, { status: 400, statusText: 'Bad Request' });
    await stable();
    expect(el().querySelector('[data-error-for=title]')?.textContent).toContain('Title is required');
  });

  it('normal mode has no hide toggle anywhere', async () => {
    await render(NORMAL_FIELDS);
    page().skipTmdb();
    await stable();
    expect(el().querySelector('.hide-toggle')).toBeNull();
    expect(el().textContent).not.toMatch(/hidden/i);
  });

  it.runIf(FULL_BUILD)('full mode offers the hide toggle', async () => {
    await render(FULL_FIELDS);
    page().skipTmdb();
    await stable();
    expect(el().querySelector('.hide-toggle')).not.toBeNull();
  });

  const toggleChecked = () => el().querySelector('.hide-toggle button')?.getAttribute('aria-checked');

  it.runIf(FULL_BUILD)('full mode pre-ticks "hidden" when the preview says so, and creates the entry hidden', async () => {
    await render([...TMDB_FIELDS, HIDDEN_FIELD]);
    await toPreview({ ...HEAT_PREVIEW, hidden: true } as TmdbValues);
    expect(toggleChecked()).toBe('true');
    const preview = component(TmdbPreviewComponent);
    preview.setOwn('status', known('WANT_TO_WATCH'));
    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    expect(preview.submit()).toBe(true);
    const create = http.expectOne('/api/entries');
    expect(create.request.body).toMatchObject({ tmdbId: 949, hidden: true });
    create.flush(normalEntry('e1', 'Heat'));
  });

  it.runIf(FULL_BUILD)('full mode starts unticked for an ordinary title', async () => {
    await render([...TMDB_FIELDS, HIDDEN_FIELD]);
    await toPreview({ ...HEAT_PREVIEW, hidden: false } as TmdbValues);
    expect(toggleChecked()).toBe('false');
  });

  it.runIf(!FULL_BUILD)('the normal build has no hide toggle, even for full-mode data', async () => {
    await render([...TMDB_FIELDS, HIDDEN_FIELD]);
    await toPreview({ ...HEAT_PREVIEW, hidden: true } as TmdbValues);
    expect(el().querySelector('.hide-toggle')).toBeNull();
  });

  it('normal mode shows no hide toggle in the preview', async () => {
    await render(TMDB_FIELDS);
    await toPreview();
    expect(page().step()).toBe('preview');
    expect(el().querySelector('.hide-toggle')).toBeNull();
    expect(el().textContent).not.toMatch(/hidden/i);
  });

  it('asks the label service for suggestions', async () => {
    await render();
    page().searchLabels({ kind: 'tag', query: 'com' });
    const req = http.expectOne((r) => r.url === '/api/tags');
    expect(req.request.params.get('q')).toBe('com');
    req.flush([{ id: '1', name: 'comfort watch' }]);
    expect(page().tagSuggestions()).toEqual([{ id: '1', name: 'comfort watch' }]);
  });
});
