import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatDialogRef } from '@angular/material/dialog';
import { Router, provideRouter } from '@angular/router';
import { EntryFormComponent } from '../../components/entry-form/entry-form.component';
import { TmdbCheckComponent } from '../../components/tmdb-check/tmdb-check.component';
import { TrailerService } from '../../services/trailer.service';
import { FieldDef } from '../../models/field.model';
import { TmdbSearchResult, TmdbValues } from '../../models/tmdb.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { FULL_FIELDS, HIDDEN_FIELD, NORMAL_FIELDS, normalEntry } from '../../testing/test-entries';
import { TRAILER } from '../../testing/test-fields';
import { BREAKING_BAD_PREVIEW, HEAT_PREVIEW, HEAT_RESULT, TEST_CAST, TMDB_FIELDS } from '../../testing/test-tmdb';
import { localDate } from '../../utils/dates';
import { UNKNOWN, known } from '../../utils/field-values';
import { START_NOTE_STATE } from '../../utils/watch-format';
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

  /** The ranking status a create as Watched or Watching reads first (step 23.8): build-up. */
  const BUILD_UP = { needsRounds: true, canRank: true, unranked: 2 };
  /** The create request, after answering the ranking status read before it, if there is one. */
  function createRequest() {
    http.match('/api/ranking/status').forEach((r) => r.flush(BUILD_UP));
    return http.expectOne('/api/entries');
  }

  async function render(fields: FieldDef[] = TMDB_FIELDS) {
    fixture = TestBed.createComponent(AddPage);
    fixture.detectChanges();
    http.expectOne('/api/fields').flush(fields);
    await fixture.whenStable();
    // step 28.10: the wizard starts at the choice; these specs are about One entry
    fixture.componentInstance.chooseOne();
    fixture.detectChanges();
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

  it('walks title check, TMDB search, Check and Preview, then creates the entry from Preview', async () => {
    await render();
    await toPreview();
    expect(page().step()).toBe('check');
    expect(el().querySelector('.attribution')?.textContent).toContain('not endorsed or certified by TMDB');
    const check = component(TmdbCheckComponent);
    check.setStatus('WATCHED');
    await stable();
    const next = el().querySelector('app-tmdb-check button.next') as HTMLButtonElement;
    expect(next.textContent?.trim()).toBe('Next');
    next.click();
    await stable();
    http.expectNone('/api/entries');
    expect(page().step()).toBe('preview');
    expect(el().querySelector('.attribution')?.textContent).toContain('not endorsed or certified by TMDB');
    expect(el().querySelector('.preview-step .step-heading')?.textContent).toBe('Preview');
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    (el().querySelector('app-add-preview button.create') as HTMLButtonElement).click();
    const create = createRequest();
    expect(create.request.method).toBe('POST');
    expect(create.request.body).toMatchObject({ type: 'MOVIE', title: 'Heat', tmdbId: 949, status: 'WATCHED' });
    create.flush(normalEntry('e1', 'Heat'));
    http.expectNone((r) => r.url.includes('/watchthroughs'));
    expect(navigate).toHaveBeenCalledWith(['/entries', 'e1']);
  });

  it('a movie added as Watched sends its Last watched date with the create, and nothing else', async () => {
    await render();
    await toPreview();
    const check = component(TmdbCheckComponent);
    check.setStatus('WATCHED');
    await stable();
    const date = el().querySelector('app-tmdb-check app-last-watched input') as HTMLInputElement;
    expect(date.value).toBe('2000-01-01');
    expect(check.submit()).toBe(true);
    await stable();
    expect(el().querySelector('app-add-preview [data-summary=lastWatched]')?.textContent).toContain('1 January 2000');
    vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    page().createChecked();
    const create = createRequest();
    expect(create.request.body).toMatchObject({ type: 'MOVIE', status: 'WATCHED', lastWatchedOn: '2000-01-01' });
    create.flush(normalEntry('e1', 'Heat'));
    http.expectNone((r) => r.url.includes('/watch-events') || r.url.includes('/watchthroughs'));
  });

  describe('the Preview step (step 18.10)', () => {
    const checkPane = () => el().querySelector('section.check-step') as HTMLElement;
    const line = (key: string) => el().querySelector(`[data-summary="${key}"] dd`) as HTMLElement;
    const next = async () => {
      expect(component(TmdbCheckComponent).submit()).toBe(true);
      await stable();
    };

    it('the Check step stays mounted (offstage and inert) while Preview shows; Back finds it as it was', async () => {
      await render([...TMDB_FIELDS]);
      await toPreview({ ...HEAT_PREVIEW, cast: TEST_CAST });
      const check = component(TmdbCheckComponent);
      // own values: the title switched off and retyped, a cast role ticked
      (checkPane().querySelector('[data-row=title] [role=switch]') as HTMLButtonElement).click();
      await stable();
      const title = checkPane().querySelector('[data-row=title] input') as HTMLInputElement;
      title.value = 'Heat (1995)';
      title.dispatchEvent(new Event('input'));
      (checkPane().querySelector('[data-row=cast] .attach input') as HTMLInputElement).click();
      await stable();
      await next();
      expect(page().step()).toBe('preview');
      expect(checkPane().classList).toContain('offstage');
      expect(checkPane().hasAttribute('inert')).toBe(true);
      expect(component(TmdbCheckComponent)).toBe(check);
      expect(line('title').textContent?.trim()).toBe('Heat (1995)');
      expect(line('cast').textContent?.trim()).toBe('1 role');
      (el().querySelector('app-add-preview button.back') as HTMLButtonElement).click();
      await stable();
      expect(page().step()).toBe('check');
      expect(el().querySelector('app-add-preview')).toBeNull();
      expect(checkPane().classList).not.toContain('offstage');
      expect(checkPane().hasAttribute('inert')).toBe(false);
      expect(component(TmdbCheckComponent)).toBe(check);
      expect(checkPane().querySelector('[data-row=title] [role=switch]')?.getAttribute('aria-checked')).toBe('false');
      expect(checkPane().querySelector('[data-row=title] input')).toBe(title);
      expect(title.value).toBe('Heat (1995)');
      expect((checkPane().querySelector('[data-row=cast] .attach input') as HTMLInputElement).checked).toBe(true);
      expect(document.activeElement).toBe(checkPane().querySelector('.step-heading'));
      // the summary follows a change made after Back
      check.setOwn('title', known('Heat (Mann)'));
      await stable();
      await next();
      expect(line('title').textContent?.trim()).toBe('Heat (Mann)');
      expect(document.activeElement).toBe(el().querySelector('.preview-step .step-heading'));
    });

    it('Create sends exactly the request the Check step emitted', async () => {
      await render();
      await toPreview();
      const emitted: unknown[] = [];
      component(TmdbCheckComponent).checked.subscribe((r) => emitted.push(r.request));
      await next();
      vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      page().createChecked();
      const create = createRequest();
      expect(create.request.body).toEqual(emitted[0]);
      create.flush(normalEntry('e1', 'Heat'));
    });

    it('"Watch trailer" opens the overlay; "Unknown" without a trailer or with an unknown one', async () => {
      const play = vi.spyOn(TestBed.inject(TrailerService), 'open').mockReturnValue(null);
      await render([...TMDB_FIELDS, TRAILER]);
      await toPreview({ ...HEAT_PREVIEW, trailer: '14oNcFxiVaQ' });
      await next();
      (line('trailer').querySelector('button.watch-trailer') as HTMLButtonElement).click();
      expect(play).toHaveBeenCalledWith('14oNcFxiVaQ', 'Heat');
      page().backToCheck();
      await stable();
      const check = component(TmdbCheckComponent);
      (checkPane().querySelector('[data-row=trailer] [role=switch]') as HTMLButtonElement).click();
      await stable();
      check.setOwn('trailer', UNKNOWN);
      await next();
      expect(line('trailer').querySelector('button')).toBeNull();
      expect(line('trailer').textContent?.trim()).toBe('Unknown');
    });

    it('a failed create shows its lines in Preview and under the rows in Check', async () => {
      await render();
      await toPreview();
      await next();
      page().createChecked();
      createRequest()
        .flush({ errors: { title: 'is too long' } }, { status: 400, statusText: 'Bad Request' });
      await stable();
      expect(page().step()).toBe('preview');
      expect(el().querySelector('app-add-preview [role=alert]')?.textContent?.trim()).toBe('Title is too long');
      page().backToCheck();
      await stable();
      expect(checkPane().querySelector('[data-error-for=title]')?.textContent?.trim()).toBe('is too long');
    });
  });

  describe('Watching for a series (U7)', () => {
    const BB_RESULT: TmdbSearchResult = {
      tmdbId: 1396,
      type: 'SERIES',
      title: 'Breaking Bad',
      releaseDate: '2008-01-20',
      year: 2008,
    };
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

    async function toSeriesCheck() {
      await render();
      page().setType('SERIES');
      page().setTitle('Breaking Bad');
      page().checkTitle();
      expectSimilar({ title: 'Breaking Bad', type: 'SERIES' }).flush([]);
      http.expectOne((r) => r.url === '/api/tmdb/search').flush([BB_RESULT]);
      await stable();
      page().pick(BB_RESULT);
      expectSimilar({ type: 'SERIES', tmdbId: '1396' }).flush([]);
      http.expectOne((r) => r.url === '/api/tmdb/preview').flush(BREAKING_BAD_PREVIEW);
      await stable();
    }
    const watching = async (season?: string, episode?: string) => {
      const check = component(TmdbCheckComponent);
      check.setStatus('WATCHING');
      if (season) check.setStartSeason(season);
      if (episode) check.setStartEpisode(episode);
      await stable();
      expect(check.submit()).toBe(true);
      await stable();
    };

    it('creates with Watchlist, then starts the watchthrough on the local day at S1E1', async () => {
      await toSeriesCheck();
      await watching();
      expect(el().querySelector('app-add-preview app-status-pill')?.textContent?.trim()).toBe('Watching');
      page().createChecked();
      const create = createRequest();
      expect(create.request.body).toMatchObject({ type: 'SERIES', title: 'Breaking Bad', status: 'WANT_TO_WATCH' });
      create.flush({ ...normalEntry('e7', 'Breaking Bad'), type: 'SERIES' });
      const start = http.expectOne('/api/entries/e7/watchthroughs');
      expect(start.request.method).toBe('POST');
      expect(start.request.body).toEqual({ startedOn: localDate(), currentSeason: 1, currentEpisode: 1 });
      expect(ref.close).not.toHaveBeenCalled();
      start.flush({ id: 'w1', status: 'IN_PROGRESS', createdAt: '2026-11-23T08:00:00Z' });
      // step 23.8: a started watchthrough makes the series eligible: the library opens its ranking rounds
      expect(ref.close).toHaveBeenCalledWith({ entryId: 'e7', ranking: { before: BUILD_UP } });
    });

    it('Watched sends the Last watched date with the create; the backend logs the finished watchthrough', async () => {
      await toSeriesCheck();
      const check = component(TmdbCheckComponent);
      check.setStatus('WATCHED');
      check.setLastWatched('2019-09-09');
      await stable();
      expect(check.submit()).toBe(true);
      await stable();
      page().createChecked();
      const create = createRequest();
      expect(create.request.body).toMatchObject({ type: 'SERIES', status: 'WATCHED', lastWatchedOn: '2019-09-09' });
      create.flush({ ...normalEntry('e7', 'Breaking Bad'), type: 'SERIES' });
      http.expectNone((r) => r.url.includes('/watchthroughs'));
      expect(ref.close).toHaveBeenCalledWith({ entryId: 'e7' });
    });

    it('step 23.8: Watched reads the ranking status before the create and hands the rounds to the library', async () => {
      await toSeriesCheck();
      component(TmdbCheckComponent).setStatus('WATCHED');
      await stable();
      expect(component(TmdbCheckComponent).submit()).toBe(true);
      await stable();
      page().createChecked();
      // the create waits for the status: it must describe the other entries only (spec 14.2)
      const status = http.expectOne('/api/ranking/status');
      http.expectNone('/api/entries');
      const settled = { needsRounds: false, canRank: true, unranked: 0 };
      status.flush(settled);
      http.expectOne('/api/entries').flush({ ...normalEntry('e7', 'Breaking Bad'), type: 'SERIES', unranked: true });
      expect(ref.close).toHaveBeenCalledWith({ entryId: 'e7', ranking: { before: settled } });
    });

    it('step 23.8: a status that fails to load still creates (1 round later)', async () => {
      await toSeriesCheck();
      component(TmdbCheckComponent).setStatus('WATCHED');
      await stable();
      expect(component(TmdbCheckComponent).submit()).toBe(true);
      await stable();
      page().createChecked();
      http.expectOne('/api/ranking/status').flush(null, { status: 500, statusText: 'Server Error' });
      http.expectOne('/api/entries').flush({ ...normalEntry('e7', 'Breaking Bad'), type: 'SERIES', unranked: true });
      expect(ref.close).toHaveBeenCalledWith({ entryId: 'e7', ranking: { before: null } });
    });

    it('sends an overwritten season and episode as typed', async () => {
      await toSeriesCheck();
      await watching('2', '5');
      page().createChecked();
      createRequest().flush({ ...normalEntry('e7', 'Breaking Bad'), type: 'SERIES' });
      const start = http.expectOne('/api/entries/e7/watchthroughs');
      expect(start.request.body).toMatchObject({ currentSeason: 2, currentEpisode: 5 });
      start.flush({ id: 'w1', status: 'IN_PROGRESS', createdAt: '2026-11-23T08:00:00Z' });
    });

    it('a failing start still opens the entry, with the note; nothing is deleted or retried', async () => {
      await toSeriesCheck();
      await watching();
      page().createChecked();
      createRequest().flush({ ...normalEntry('e7', 'Breaking Bad'), type: 'SERIES' });
      http
        .expectOne('/api/entries/e7/watchthroughs')
        .flush({ errors: { currentSeason: "Season 1 doesn't exist." } }, { status: 400, statusText: 'Bad Request' });
      expect(ref.close).toHaveBeenCalledWith({
        entryId: 'e7',
        note: "Added to your watchlist, but the watchthrough could not be started (Season 1 doesn't exist). Start it below.",
      });
      http.expectNone(() => true);
    });

    it('without a dialog the page opens the entry itself, passing the note in the navigation state', async () => {
      TestBed.resetTestingModule();
      TestBed.configureTestingModule({
        imports: [AddPage],
        providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
      });
      http = TestBed.inject(HttpTestingController);
      await toSeriesCheck();
      await watching();
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      page().createChecked();
      createRequest().flush({ ...normalEntry('e7', 'Breaking Bad'), type: 'SERIES' });
      http.expectOne('/api/entries/e7/watchthroughs').flush(null, { status: 500, statusText: 'Server Error' });
      expect(navigate).toHaveBeenCalledWith(['/entries', 'e7'], {
        state: {
          [START_NOTE_STATE]:
            'Added to your watchlist, but the watchthrough could not be started (The server had a problem. Try again in a moment). Start it below.',
        },
      });
    });
  });

  describe('Add by hand (step 18.11)', () => {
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

    const form = () => component(EntryFormComponent);
    const row = (key: string) => el().querySelector(`[data-row=${key}]`) as HTMLElement;
    const manual = async (type: 'MOVIE' | 'SERIES', title = 'Heat') => {
      await render([...NORMAL_FIELDS, TRAILER]);
      page().setType(type);
      page().setTitle(title);
      page().skipTmdb();
      await stable();
    };
    const fillTheRest = () => {
      for (const key of ['originalTitle', 'description', 'releaseDate', 'runtimeMinutes', 'seriesStatus']) {
        form().set(key, UNKNOWN);
      }
      form().set('tag', known(['crime']));
    };
    const click = async (selector: string) => {
      (el().querySelector(selector) as HTMLButtonElement).click();
      await stable();
    };

    it('shows the Title step\u2019s title in a row, Cancel and Create, and no step bar', async () => {
      await manual('MOVIE');
      expect(el().querySelector('.steps')).toBeNull();
      expect((row('title').querySelector('input') as HTMLInputElement).value).toBe('Heat');
      expect([...el().querySelectorAll('app-entry-form .actions button')].map((b) => b.textContent?.trim())).toEqual([
        'Cancel',
        'Create',
      ]);
      expect(el().querySelector('app-entry-form app-toggle-switch')).toBeNull();
    });

    it('creates a movie and no watchthrough', async () => {
      await manual('MOVIE');
      fillTheRest();
      await click('app-entry-form button[type=submit]');
      http.expectNone('/api/ranking/status'); // a Watchlist entry doesn't take part in the ranking (step 23.8)
      const create = createRequest();
      expect(create.request.body).toMatchObject({ type: 'MOVIE', title: 'Heat', status: 'WANT_TO_WATCH' });
      create.flush(normalEntry('e1', 'Heat'));
      http.expectNone((r) => r.url.includes('/watchthroughs'));
      expect(ref.close).toHaveBeenCalledWith({ entryId: 'e1' });
    });

    it('Watched shows the Last watched date (1 January 2000) and sends it with the one create', async () => {
      await manual('SERIES', 'Breaking Bad');
      fillTheRest();
      expect(row('status').querySelector('app-last-watched')).toBeNull();
      await click('[data-row=status] [data-value=WATCHED]');
      expect((row('status').querySelector('app-last-watched input') as HTMLInputElement).value).toBe('2000-01-01');
      await click('app-entry-form button[type=submit]');
      const create = createRequest();
      expect(create.request.body).toMatchObject({ type: 'SERIES', status: 'WATCHED', lastWatchedOn: '2000-01-01' });
      create.flush({ ...normalEntry('e7', 'Breaking Bad'), type: 'SERIES' });
      http.expectNone((r) => r.url.includes('/watchthroughs') || r.url.includes('/watch-events'));
      expect(ref.close).toHaveBeenCalledWith({ entryId: 'e7' });
    });

    it('Watching is only there for a series, and the type switch takes it away again', async () => {
      await manual('MOVIE');
      expect(row('status').querySelector('[data-value=WATCHING]')).toBeNull();
      page().setType('SERIES');
      await stable();
      await click('[data-row=status] [data-value=WATCHING]');
      expect(row('status').querySelector('app-start-progress')).not.toBeNull();
      page().setType('MOVIE');
      await stable();
      expect(row('status').querySelector('app-start-progress')).toBeNull();
      expect(row('status').querySelector('[aria-checked=true]')?.getAttribute('data-value')).toBe('WANT_TO_WATCH');
    });

    it('with Watching it creates with Watchlist, then starts the watchthrough on the local day at S1E1', async () => {
      await manual('SERIES', 'Breaking Bad');
      fillTheRest();
      await click('[data-row=status] [data-value=WATCHING]');
      await click('app-entry-form button[type=submit]');
      const create = createRequest();
      expect(create.request.body).toMatchObject({ type: 'SERIES', title: 'Breaking Bad', status: 'WANT_TO_WATCH' });
      create.flush({ ...normalEntry('e7', 'Breaking Bad'), type: 'SERIES' });
      const start = http.expectOne('/api/entries/e7/watchthroughs');
      expect(start.request.body).toEqual({ startedOn: localDate(), currentSeason: 1, currentEpisode: 1 });
      start.flush({ id: 'w1', status: 'IN_PROGRESS', createdAt: '2026-11-23T08:00:00Z' });
      // step 23.8: a started watchthrough makes the series eligible: the library opens its ranking rounds
      expect(ref.close).toHaveBeenCalledWith({ entryId: 'e7', ranking: { before: BUILD_UP } });
    });

    it('sends a typed season and episode, and a failing start opens the entry with the note', async () => {
      await manual('SERIES', 'Breaking Bad');
      fillTheRest();
      await click('[data-row=status] [data-value=WATCHING]');
      for (const [name, text] of [
        ['currentSeason', '2'],
        ['currentEpisode', '5'],
      ]) {
        const input = row('status').querySelector(`input[name=${name}]`) as HTMLInputElement;
        input.value = text;
        input.dispatchEvent(new Event('input'));
      }
      await click('app-entry-form button[type=submit]');
      createRequest().flush({ ...normalEntry('e7', 'Breaking Bad'), type: 'SERIES' });
      const start = http.expectOne('/api/entries/e7/watchthroughs');
      expect(start.request.body).toMatchObject({ currentSeason: 2, currentEpisode: 5 });
      start.flush({ errors: { currentEpisode: 'Season 2 has 3 episodes.' } }, { status: 400, statusText: 'Bad Request' });
      expect(ref.close).toHaveBeenCalledWith({
        entryId: 'e7',
        note: 'Added to your watchlist, but the watchthrough could not be started (Season 2 has 3 episodes). Start it below.',
      });
      http.expectNone(() => true);
    });

    it('a start with episode 0 is refused before anything is sent', async () => {
      await manual('SERIES', 'Breaking Bad');
      fillTheRest();
      await click('[data-row=status] [data-value=WATCHING]');
      const input = row('status').querySelector('input[name=currentEpisode]') as HTMLInputElement;
      input.value = '0';
      input.dispatchEvent(new Event('input'));
      expect(form().submit()).toBe(false);
      await stable();
      http.expectNone('/api/entries');
      expect(row('status').querySelector('[data-error-for=status]')?.textContent).toContain('episode 1 or more');
    });

    it('Cancel closes the dialog without saving', async () => {
      await manual('MOVIE');
      await click('app-entry-form .actions button[type=button]');
      expect(ref.close).toHaveBeenCalledWith();
      http.expectNone('/api/entries');
    });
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
      createRequest().flush(normalEntry('e1', 'Heat'));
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
      expect(el().querySelector('.check-step .warning-region')?.getAttribute('role')).toBe('status');
      expect(warning()?.closest('.warning-region')).not.toBeNull();
      expect(warning()?.textContent?.replace(/\s+/g, ' ')).toContain('You already have this TMDB title: Heat (1995, Watched)');
      expect(warning()?.querySelector('a.open-existing')?.getAttribute('href')).toBe('/entries/e9');
      expect(el().querySelector('.check-step app-tmdb-check')).not.toBeNull();
    });

    it("renders into the Check step's permanent live region, which is there (empty) without a warning (review R85)", async () => {
      // The data and the TMDB id check load together (forkJoin), so the region enters with the step; the focus goes
      // to the heading right above it.
      await render();
      await toResults();
      await pickHeat([]);
      const region = el().querySelector('.check-step .step-heading + .warning-region')!;
      expect(region.getAttribute('role')).toBe('status');
      expect(region.textContent?.trim()).toBe('');
      page().backToResults();
      await pickHeat();
      expect(el().querySelector('.check-step .warning-region .note.strong')).not.toBeNull();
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
    const req = createRequest();
    expect(req.request.body).toEqual({ type: 'MOVIE', title: 'Heat' });
    req.flush(normalEntry('e1', 'Heat'));
    expect(navigate).toHaveBeenCalledWith(['/entries', 'e1']);
  });

  it('shows the field errors of a 400 on the manual form', async () => {
    await render(NORMAL_FIELDS);
    page().skipTmdb();
    await stable();
    page().create({ type: 'MOVIE' });
    createRequest().flush({ errors: { title: 'Title is required' } }, { status: 400, statusText: 'Bad Request' });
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
    page().createChecked();
    const create = createRequest();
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
      page().dismissWarning();
      expect(component(TmdbCheckComponent).submit()).toBe(true);
      await stable();
      expect(current()).toBe('preview');
      expect(done()).toEqual(['title', 'search', 'check']);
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
      // step 28.10: leaving the choice for One entry is a step change, so the Title heading has the focus
      expect(heading().textContent).toBe('Which movie or series?');
      expect(document.activeElement).toBe(heading());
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

    it('a new step starts at the top of the dialog content, not at the old step\'s scroll offset', async () => {
      await render();
      const content = el().querySelector<HTMLElement>('.add-content')!;
      content.scrollTop = 300;
      await toResults();
      expect(content.scrollTop).toBe(0);
      expect(document.activeElement).toBe(heading());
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
      // review R85: the live region is there, empty, before the check answers, and gets the note
      const region = el().querySelector('.title-step .title-input + .duplicates-region')!;
      expect(region.getAttribute('role')).toBe('status');
      expect(region.textContent?.trim()).toBe('');
      page().setTitle('lord of the ring');
      page().next();
      expectSimilar({ title: 'lord of the ring' }).flush([
        { id: 'x', type: 'MOVIE', title: 'The Lord of the Rings', year: 2001, watching: false, sameTmdbId: false },
      ]);
      await stable();
      expect(el().querySelector('.title-step .duplicates-region')).toBe(region);
      const note = region.querySelector('app-similar-entries .note')!;
      expect(note).not.toBeNull();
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
