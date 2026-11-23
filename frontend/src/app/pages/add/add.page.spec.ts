import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialogRef } from '@angular/material/dialog';
import { Router, provideRouter } from '@angular/router';
import { EntryFormComponent } from '../../components/entry-form/entry-form.component';
import { TmdbCheckComponent } from '../../components/tmdb-check/tmdb-check.component';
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

  /** Title check with no duplicates → TMDB search → pick Heat → its data and a clean TMDB id check → Check. */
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

  it('walks title check, TMDB search and Check, then creates the entry (from Check until step 18.10)', async () => {
    await render();
    await toPreview();
    expect(page().step()).toBe('check');
    expect(el().querySelector('.attribution')?.textContent).toContain('not endorsed or certified by TMDB');
    const preview = component(TmdbCheckComponent);
    preview.setStatus('WATCHED');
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
    const next = el().querySelector('.title-step .next') as HTMLButtonElement;
    expect(next.textContent?.trim()).toBe('This is a new entry');
    next.click();
    http.expectOne((r) => r.url === '/api/tmdb/search').flush([]);
    await stable();
    expect(page().step()).toBe('search');
    expect(el().textContent).toContain('TMDB found nothing');
  });

  describe('the strong warning at the top of Check (step 18.9)', () => {
    const SAME = { id: 'e9', type: 'MOVIE' as const, title: 'Heat', year: 1995, status: 'WATCHED' as const, watching: false, sameTmdbId: true };
    const warning = () => el().querySelector('.check-step .warning-slot .note.strong');

    /** Picks Heat; the data and the TMDB id check load together (answered in either order). */
    async function pickHeat(same: unknown[] = [SAME]) {
      page().pick(HEAT_RESULT);
      http.expectOne((r) => r.url === '/api/tmdb/preview').flush(HEAT_PREVIEW);
      expectSimilar({ type: 'MOVIE', tmdbId: '949' }).flush(same);
      await stable();
    }

    async function toResults() {
      page().setTitle('Heat');
      page().checkTitle();
      expectSimilar({ title: 'Heat' }).flush([]);
      http.expectOne((r) => r.url === '/api/tmdb/search').flush([HEAT_RESULT]);
      await stable();
    }

    it('shows above the rows when a visible entry has the same TMDB id, with "Open it"', async () => {
      await render();
      await toResults();
      await pickHeat();
      expect(page().step()).toBe('check');
      expect(warning()?.textContent?.replace(/\s+/g, ' ')).toContain('You already have this TMDB title: Heat (1995, Watched)');
      expect(warning()?.querySelector('a.open-existing')?.getAttribute('href')).toBe('/entries/e9');
      expect(el().querySelector('.check-step app-tmdb-check')).not.toBeNull();
    });

    it('is not there without a same TMDB id, or when the check fails', async () => {
      await render();
      await toResults();
      await pickHeat([]);
      expect(warning()).toBeNull();
      page().backToResults();
      page().pick(HEAT_RESULT);
      expectSimilar({ tmdbId: '949' }).flush({}, { status: 500, statusText: 'Server Error' });
      http.expectOne((r) => r.url === '/api/tmdb/preview').flush(HEAT_PREVIEW);
      await stable();
      expect(page().step()).toBe('check');
      expect(warning()).toBeNull();
    });

    it('"This is a new entry" collapses it, and it stays dismissed for that title (back to TMDB and the same pick)', async () => {
      vi.useFakeTimers();
      try {
        await render();
        await toResults();
        await pickHeat();
        (warning()!.querySelector('.proceed') as HTMLButtonElement).click();
        fixture.detectChanges();
        // collapsing: still there with the collapse class, not focusable
        const slot = el().querySelector('.warning-slot')!;
        expect(slot.classList).toContain('collapsed');
        expect(slot.hasAttribute('inert')).toBe(true);
        expect(document.activeElement).toBe(el().querySelector('.step-heading'));
        vi.advanceTimersByTime(300);
        fixture.detectChanges();
        expect(el().querySelector('.warning-slot')).toBeNull();

        (el().querySelector('app-tmdb-check .back') as HTMLButtonElement).click();
        fixture.detectChanges();
        expect(page().step()).toBe('search');
        page().pick(HEAT_RESULT);
        http.expectOne((r) => r.url === '/api/tmdb/preview').flush(HEAT_PREVIEW);
        expectSimilar({ tmdbId: '949' }).flush([SAME]);
        fixture.detectChanges();
        expect(page().step()).toBe('check');
        expect(el().querySelector('.warning-slot')).toBeNull();
      } finally {
        vi.useRealTimers();
      }
    });

    it('another TMDB title with a same entry shows its own warning', async () => {
      await render();
      await toResults();
      await pickHeat();
      (warning()!.querySelector('.proceed') as HTMLButtonElement).click();
      page().backToResults();
      const other = { ...HEAT_RESULT, tmdbId: 950 };
      page().pick(other);
      http.expectOne((r) => r.url === '/api/tmdb/preview').flush({ ...HEAT_PREVIEW, tmdbId: 950 });
      expectSimilar({ tmdbId: '950' }).flush([{ ...SAME, id: 'e10' }]);
      await stable();
      expect(warning()).not.toBeNull();
    });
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
    (el().querySelector('.error-actions .skip') as HTMLButtonElement).click();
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
    const preview = component(TmdbCheckComponent);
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
    expect(page().step()).toBe('check');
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

  describe('dialog shell, Title, TMDB and error screens (step 18.8)', () => {
    const current = () => el().querySelector('.steps [aria-current="step"]')?.getAttribute('data-step') ?? null;
    const done = () => [...el().querySelectorAll('.steps li.done')].map((li) => li.getAttribute('data-step'));
    const heading = () => el().querySelector('.step-heading') as HTMLElement;
    const button = (selector: string) => el().querySelector(selector) as HTMLButtonElement;
    const typeOption = (label: string) =>
      [...el().querySelectorAll('.title-step app-segmented-control [role="radio"]')].find((o) =>
        o.textContent?.includes(label),
      ) as HTMLButtonElement;

    /** Title "Heat" checked without duplicates, the TMDB search answered with Heat. */
    async function toResults() {
      page().setTitle('Heat');
      page().next();
      expectSimilar({ title: 'Heat' }).flush([]);
      http.expectOne((r) => r.url === '/api/tmdb/search').flush([HEAT_RESULT]);
      await stable();
    }

    it('the step bar lists Title · TMDB · Check · Preview and marks the current step', async () => {
      await render();
      const steps = el().querySelector('ol.steps')!;
      expect([...steps.querySelectorAll('li')].map((li) => li.textContent?.trim().replace(/\s+/g, ' '))).toEqual([
        '1 Title',
        '2 TMDB',
        '3 Check',
        '4 Preview',
      ]);
      expect(steps.querySelectorAll('li .segment[aria-hidden="true"]').length).toBe(4);
      expect(current()).toBe('title');
      expect(done()).toEqual([]);
      await toResults();
      expect(current()).toBe('search');
      expect(done()).toEqual(['title']);
      page().pick(HEAT_RESULT);
      expectSimilar({ tmdbId: '949' }).flush([{ id: 'e9', type: 'MOVIE', title: 'Heat', watching: false, sameTmdbId: true }]);
      http.expectOne((r) => r.url === '/api/tmdb/preview').flush(HEAT_PREVIEW);
      await stable();
      expect(current()).toBe('check');
      expect(done()).toEqual(['title', 'search']);
      expect(el().querySelectorAll('.steps [aria-current]').length).toBe(1);
    });

    it('Add by hand has no step bar', async () => {
      await render(NORMAL_FIELDS);
      page().skipTmdb();
      await stable();
      expect(el().querySelector('ol.steps')).toBeNull();
      expect(heading().textContent).toBe('Add by hand');
    });

    it('every step change moves the focus to the new step\'s heading, opening does not', async () => {
      await render();
      expect(document.activeElement).not.toBe(heading());
      await toResults();
      expect(heading().textContent).toBe('Pick it on TMDB');
      expect(document.activeElement).toBe(heading());
      button('.back-to-title').click();
      await stable();
      expect(page().step()).toBe('title');
      expect(document.activeElement).toBe(heading());
      button('.skip').click();
      await stable();
      expect(document.activeElement).toBe(heading());
      expect(heading().getAttribute('tabindex')).toBe('-1');
    });

    it('the new step slides in from the side it comes from', async () => {
      await render();
      expect(el().querySelector('.step-pane')?.getAttribute('data-direction')).toBe('forward');
      await toResults();
      expect(el().querySelector('.step-pane')?.getAttribute('data-direction')).toBe('forward');
      page().backToTitle();
      await stable();
      expect(el().querySelector('.step-pane')?.getAttribute('data-direction')).toBe('back');
    });

    it('Movie / Series is a sliding radio group; the pick goes into the duplicate check and the search', async () => {
      await render();
      expect(el().querySelector('mat-button-toggle-group')).toBeNull();
      const group = el().querySelector('.title-step app-segmented-control [role="radiogroup"]')!;
      expect(group.getAttribute('aria-label')).toBe('Type');
      expect(typeOption('Movie').getAttribute('aria-checked')).toBe('true');
      typeOption('Series').click();
      await stable();
      expect(page().type()).toBe('SERIES');
      expect(typeOption('Series').getAttribute('aria-checked')).toBe('true');
      page().setTitle('Heat');
      await stable();
      button('.title-step .next').click();
      expectSimilar({ title: 'Heat', type: 'SERIES' }).flush([]);
      const search = http.expectOne((r) => r.url === '/api/tmdb/search');
      expect(search.request.params.get('type')).toBe('SERIES');
      search.flush([]);
    });

    it('the duplicate note shows under the input; changing the title or type removes it and the button reads Next', async () => {
      await render();
      expect(button('.title-step .next').textContent?.trim()).toBe('Next');
      expect(button('.title-step .next').disabled).toBe(true);
      page().setTitle('lord of the ring');
      page().next();
      expectSimilar({ title: 'lord of the ring' }).flush([
        { id: 'x', type: 'MOVIE', title: 'The Lord of the Rings', year: 2001, watching: false, sameTmdbId: false },
      ]);
      await stable();
      const note = el().querySelector('.title-step .title-input + app-similar-entries .note')!;
      expect(note.getAttribute('role')).toBe('status');
      expect(note.querySelector('a.open-existing')?.getAttribute('href')).toBe('/entries/x');
      expect(button('.title-step .next').textContent?.trim()).toBe('This is a new entry');
      expect(el().querySelectorAll('.title-step button[mat-flat-button]').length).toBe(1);
      page().setTitle('lord of the rings');
      await stable();
      expect(el().querySelector('app-similar-entries')).toBeNull();
      expect(button('.title-step .next').textContent?.trim()).toBe('Next');
      page().next();
      expectSimilar({ title: 'lord of the rings' }).flush([
        { id: 'x', type: 'MOVIE', title: 'The Lord of the Rings', year: 2001, watching: false, sameTmdbId: false },
      ]);
      await stable();
      typeOption('Series').click();
      await stable();
      expect(el().querySelector('app-similar-entries')).toBeNull();
    });

    it('Enter in the title input runs the check (the form submits the primary button)', async () => {
      await render();
      page().setTitle('Heat');
      await stable();
      el().querySelector('form.title-step')!.dispatchEvent(new Event('submit', { cancelable: true }));
      expectSimilar({ title: 'Heat' }).flush([]);
      http.expectOne((r) => r.url === '/api/tmdb/search').flush([]);
      await stable();
      expect(page().step()).toBe('search');
    });

    it('a picked card is aria-pressed while its data loads; Back and Skip TMDB stay', async () => {
      await render();
      await toResults();
      expect(button('.search-step .back-to-title').textContent?.trim()).toBe('Back');
      expect(button('.search-step .skip-tmdb').textContent?.trim()).toBe('Skip TMDB');
      expect(el().querySelector('.attribution')).not.toBeNull();
      button('[data-tmdb-id="949"]').click();
      await stable();
      expect(button('[data-tmdb-id="949"]').getAttribute('aria-pressed')).toBe('true');
      expect(el().querySelector('mat-progress-bar')).not.toBeNull();
      button('[data-tmdb-id="949"]').click(); // a second pick while loading sends nothing
      expectSimilar({ tmdbId: '949' }).flush([]);
      await stable();
      expect(button('[data-tmdb-id="949"]').getAttribute('aria-pressed')).toBe('true');
      http.expectOne((r) => r.url === '/api/tmdb/preview').flush(HEAT_PREVIEW);
      await stable();
      expect(page().step()).toBe('check');
      expect(el().querySelector('mat-progress-bar')).toBeNull();
    });

    describe('TMDB not reachable', () => {
      const failSearch = () =>
        http
          .expectOne((r) => r.url === '/api/tmdb/search')
          .flush({ errors: { tmdb: 'TMDB is not available right now.' } }, { status: 503, statusText: 'Service Unavailable' });

      async function toSearchError() {
        page().setTitle('Heat');
        page().next();
        expectSimilar({ title: 'Heat' }).flush([]);
        failSearch();
        await stable();
      }

      it('shows the error note with the cause and its three actions (Try again the primary)', async () => {
        await render();
        await toSearchError();
        const note = el().querySelector('.note.tmdb-error')!;
        expect(note.getAttribute('role')).toBe('alert');
        expect(note.textContent).toContain('TMDB is not available right now.');
        const actions = [...el().querySelectorAll('.error-actions button')].map((b) => b.textContent?.trim());
        expect(actions).toEqual(['Back', 'Add by hand', 'Try again']);
        expect(el().querySelectorAll('.search-step button[mat-flat-button]').length).toBe(1);
        expect(button('.error-actions .retry').hasAttribute('mat-flat-button')).toBe(true);
        expect(el().querySelector('.skip-tmdb')).toBeNull();
      });

      it('Try again searches again', async () => {
        await render();
        await toSearchError();
        button('.error-actions .retry').click();
        http.expectOne((r) => r.url === '/api/tmdb/search').flush([HEAT_RESULT]);
        await stable();
        expect(el().querySelector('.tmdb-error')).toBeNull();
        expect(el().querySelector('[data-tmdb-id="949"]')).not.toBeNull();
      });

      it('Back goes to the Title step, Add by hand to the manual form', async () => {
        await render();
        await toSearchError();
        button('.error-actions .error-back').click();
        await stable();
        expect(page().step()).toBe('title');
        await toSearchError();
        button('.error-actions .skip').click();
        await stable();
        expect(page().step()).toBe('manual');
      });

      it('a failed pick shows the note; Try again loads that title again, Back returns to the results', async () => {
        await render();
        await toResults();
        page().pick(HEAT_RESULT);
        expectSimilar({ tmdbId: '949' }).flush([]);
        http
          .expectOne((r) => r.url === '/api/tmdb/preview')
          .flush({}, { status: 502, statusText: 'Bad Gateway' });
        await stable();
        expect(page().step()).toBe('search');
        expect(el().querySelector('.note.tmdb-error')?.textContent).toContain('TMDB is not available right now.');
        button('.error-actions .retry').click();
        expectSimilar({ tmdbId: '949' }).flush([]);
        const again = http.expectOne((r) => r.url === '/api/tmdb/preview');
        expect(again.request.params.get('tmdbId')).toBe('949');
        again.flush({}, { status: 502, statusText: 'Bad Gateway' });
        await stable();
        button('.error-actions .error-back').click();
        await stable();
        expect(page().step()).toBe('search');
        expect(el().querySelector('.tmdb-error')).toBeNull();
        expect(button('[data-tmdb-id="949"]').getAttribute('aria-pressed')).toBe('false');
      });
    });
  });
});
