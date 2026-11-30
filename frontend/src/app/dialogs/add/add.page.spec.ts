import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import type { HttpRequest } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Subject, of } from 'rxjs';
import { Router, provideRouter } from '@angular/router';
import { CollectionFillComponent } from '../../components/collection-fill/collection-fill.component';
import { EntryFormComponent } from '../../components/entry-form/entry-form.component';
import { TmdbCheckComponent } from '../../components/tmdb-check/tmdb-check.component';
import { TrailerService } from '../../services/trailer.service';
import { Collection } from '../../models/collection.model';
import { FieldDef } from '../../models/field.model';
import { SimilarEntry, TmdbSearchResult, TmdbValues } from '../../models/tmdb.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { FULL_FIELDS, HIDDEN_FIELD, NORMAL_FIELDS, fullEntry, normalEntry, page as entryPage } from '../../testing/test-entries';
import { TRAILER } from '../../testing/test-fields';
import { BREAKING_BAD_PREVIEW, HEAT_PREVIEW, HEAT_RESULT, TEST_CAST, TMDB_FIELDS } from '../../testing/test-tmdb';
import { localDate } from '../../utils/dates';
import { UNKNOWN, known } from '../../utils/field-values';
import { START_NOTE_STATE } from '../../utils/watch-format';
import { AddDialogData, AddPage } from './add.page';


/**
 * Step 28.16: answers the next confirmations (closing with input or pending work) with `answer`, without a real dialog;
 * the spy's calls hold each question's data.
 */
function answerConfirmations(answer: string) {
  return vi
    .spyOn(MatDialog.prototype, 'open')
    .mockImplementation((() => ({ afterClosed: () => of(answer) })) as never);
}

/**
 * After each test: no request left open. Spies and the test module go even when that check fails: a throwing
 * `afterEach` skips the later ones (Angular's own reset among them), so one failure would break every test after it.
 */
function cleanUp(http: HttpTestingController) {
  vi.restoreAllMocks();
  try {
    http.verify();
  } finally {
    TestBed.resetTestingModule();
  }
}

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

  afterEach(() => cleanUp(http));

  /** The ranking status a create as Watched or Watching reads first (step 23.8): build-up. */
  const BUILD_UP = { needsRounds: true, canRank: true, unranked: 2 };
  /** The create request, after answering the ranking status read before it, if there is one. */
  function createRequest() {
    http.match('/api/ranking/status').forEach((r) => r.flush(BUILD_UP));
    return http.expectOne('/api/entries');
  }

  async function render(fields: FieldDef[] = TMDB_FIELDS, collections: Collection[] = []) {
    fixture = TestBed.createComponent(AddPage);
    fixture.detectChanges();
    http.expectOne('/api/fields').flush(fields);
    // step 28.11: the collections row's list, read when the dialog opens
    http.expectOne('/api/collections').flush(collections);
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

  describe('shorts added with the new entry', () => {
    const LINKS = ['https://www.youtube.com/shorts/xizCjjwdhIw', 'https://youtu.be/auQMz7wBCM0'];
    /** Types (or pastes) into the Shorts row's field, without Enter. */
    const type = async (selector: string, value: string) => {
      const field = el().querySelector(selector) as HTMLTextAreaElement;
      field.value = value;
      field.dispatchEvent(new Event('input'));
      await stable();
    };
    /** Types into the Shorts row's field and presses Enter: the links become pills. */
    const enter = async (selector: string, value: string) => {
      await type(selector, value);
      el().querySelector(selector)!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', cancelable: true }));
      await stable();
    };
    /** Answers the title lookup of a new pill (`GET /api/shorts/title`). */
    const lookUp = async (video: string, title?: string) => {
      http
        .expectOne((r) => r.url === '/api/shorts/title' && r.params.get('link') === video)
        .flush(title ? { video, title } : { video });
      await stable();
    };
    const pills = () => [...el().querySelectorAll<HTMLElement>('app-shorts-input .pill')];
    const tick = () => new Promise((done) => setTimeout(done));

    it('Check: a wrong link holds Next back; good ones show in the Preview and are added after the create', async () => {
      await render();
      await toPreview();
      await enter('#check-shorts', 'https://vimeo.com/1');
      expect(pills().map((p) => p.classList.contains('bad'))).toEqual([true]);
      expect(component(TmdbCheckComponent).submit()).toBe(false);
      await stable();
      expect(page().step()).toBe('check');
      expect(el().querySelector('[data-error-for=shorts]')?.textContent?.trim()).toBe('Not a YouTube Short link');
      // the wrong pill stays until removed; then the error goes
      (pills()[0].querySelector('button.remove') as HTMLButtonElement).click();
      await stable();
      expect(pills()).toEqual([]);
      expect(el().querySelector('[data-error-for=shorts]')).toBeNull();
      // two links pasted on two lines: two pills, each showing YouTube's title once looked up
      await enter('#check-shorts', LINKS.join('\n'));
      await lookUp('xizCjjwdhIw', 'Puppies');
      await lookUp('auQMz7wBCM0', 'Kittens');
      expect(pills().map((p) => p.querySelector('.text')?.textContent)).toEqual(['Puppies', 'Kittens']);
      expect(el().querySelector('[data-error-for=shorts]')).toBeNull();
      expect(component(TmdbCheckComponent).submit()).toBe(true);
      await stable();
      expect(el().querySelector('[data-summary=shorts] dd')?.textContent?.trim()).toBe('2 shorts');
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      page().createChecked();
      const create = createRequest();
      expect(create.request.body).not.toHaveProperty('shorts');
      http.expectNone('/api/entries/e1/shorts');
      create.flush(normalEntry('e1', 'Heat'));
      const add = http.expectOne('/api/entries/e1/shorts');
      expect(add.request.body).toEqual({ links: LINKS });
      expect(navigate).not.toHaveBeenCalled(); // the entry opens once its shorts are there
      add.flush([]);
      expect(navigate).toHaveBeenCalledWith(['/entries', 'e1']);
    });

    it('the Shorts row is optional, and the entry options head both creation forms', async () => {
      await render();
      await toPreview();
      expect(el().querySelector('form.tmdb-check')?.firstElementChild?.tagName).toBe('APP-ENTRY-OPTIONS');
      expect(component(TmdbCheckComponent).submit()).toBe(true);
      await stable();
      expect(el().querySelector('[data-summary=shorts]')).toBeNull();
      page().skipTmdb();
      await stable();
      expect(el().querySelector('form.entry-form')?.firstElementChild?.tagName).toBe('APP-ENTRY-OPTIONS');
      expect(el().querySelector('#new-entry-shorts')).not.toBeNull();
    });

    it('shorts that can not be added leave the entry made and say so until dismissed', async () => {
      const open = vi.spyOn(TestBed.inject(MatSnackBar), 'open').mockReturnValue(undefined as never);
      await render();
      await toPreview();
      await enter('#check-shorts', LINKS[0]);
      await lookUp('xizCjjwdhIw', 'Puppies');
      expect(component(TmdbCheckComponent).submit()).toBe(true);
      await stable();
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      page().createChecked();
      createRequest().flush(normalEntry('e1', 'Heat'));
      http.expectOne('/api/entries/e1/shorts').flush('', { status: 500, statusText: 'Server Error' });
      expect(open).toHaveBeenCalledTimes(1);
      expect(open.mock.calls[0][0]).toMatch(/^The shorts of "Heat" could not be added \(.+\)\. Add them with/);
      expect(open.mock.calls[0][1]).toBe('OK');
      expect(navigate).toHaveBeenCalledWith(['/entries', 'e1']);
    });

    it('Several entries: the shorts are added on Done, after their entry', async () => {
      await render();
      page().chooseSeveral();
      await stable();
      await toPreview();
      // a link typed without Enter is taken by Next (it becomes a pill and its title is looked up)
      await type('#check-shorts', LINKS[1]);
      expect(component(TmdbCheckComponent).submit()).toBe(true);
      await stable();
      await lookUp('auQMz7wBCM0');
      page().createChecked();
      http.expectNone('/api/entries');
      const done = page().done();
      await tick();
      createRequest().flush(normalEntry('e1', 'Heat'));
      await tick();
      const add = http.expectOne('/api/entries/e1/shorts');
      expect(add.request.body).toEqual({ links: [LINKS[1]] });
      add.flush([]);
      await done;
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

    it('shows the Title step\u2019s title in a row, Cancel and Next, and the step bar at Check (step 28.17)', async () => {
      await manual('MOVIE');
      expect(el().querySelector('.steps li.current')?.getAttribute('data-step')).toBe('check');
      expect((row('title').querySelector('input') as HTMLInputElement).value).toBe('Heat');
      expect([...el().querySelectorAll('app-entry-form .actions button')].map((b) => b.textContent?.trim())).toEqual([
        'Cancel',
        'Next',
      ]);
      expect(el().querySelector('app-entry-form app-toggle-switch')).toBeNull();
    });

    it('creates a movie and no watchthrough', async () => {
      await manual('MOVIE');
      fillTheRest();
      await click('app-entry-form button[type=submit]');
      await click('app-add-preview button.create');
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
      await click('app-add-preview button.create');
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
      await click('app-add-preview button.create');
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
      await click('app-add-preview button.create');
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

    it('Cancel closes the dialog without saving, after "Discard this entry?" (step 28.16)', async () => {
      await manual('MOVIE');
      const asked = answerConfirmations('keep');
      await click('app-entry-form .actions button[type=button]');
      expect(asked.mock.calls[0][1]).toMatchObject({ data: { title: 'Discard this entry?' } });
      expect(ref.close).not.toHaveBeenCalled();
      asked.mockImplementation((() => ({ afterClosed: () => of('discard') })) as never);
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

    it('Cancel and the close button close it without a result (with input after "Discard")', async () => {
      await render(NORMAL_FIELDS);
      const asked = answerConfirmations('discard');
      (el().querySelector('.add-close') as HTMLButtonElement).click();
      expect(ref.close).toHaveBeenCalledWith();
      expect(asked).not.toHaveBeenCalled();
      page().skipTmdb();
      await stable();
      page().back();
      expect(asked).toHaveBeenCalledTimes(1);
      expect(ref.close).toHaveBeenCalledTimes(2);
      vi.restoreAllMocks();
    });
  });

  describe('closing with Escape or a click beside it (step 28.16)', () => {
    let keys: Subject<KeyboardEvent>;
    let backdrop: Subject<MouseEvent>;
    const ref = { close: vi.fn(), disableClose: false, keydownEvents: () => keys, backdropClick: () => backdrop };

    beforeEach(() => {
      ref.close.mockClear();
      keys = new Subject<KeyboardEvent>();
      backdrop = new Subject<MouseEvent>();
      TestBed.resetTestingModule();
      TestBed.configureTestingModule({
        imports: [AddPage],
        providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(), { provide: MatDialogRef, useValue: ref }],
      });
      http = TestBed.inject(HttpTestingController);
    });

    it('closes at once at the choice and on an empty Title step; Material’s own closing is off', async () => {
      await render(NORMAL_FIELDS);
      const asked = answerConfirmations('keep');
      expect(ref.disableClose).toBe(true);
      backdrop.next(new MouseEvent('click'));
      expect(ref.close).toHaveBeenCalledTimes(1);
      page().chooseOne();
      await stable();
      keys.next(new KeyboardEvent('keydown', { key: 'Escape', cancelable: true }));
      expect(ref.close).toHaveBeenCalledTimes(2);
      expect(asked).not.toHaveBeenCalled();
      vi.restoreAllMocks();
    });

    it('asks "Discard this entry?" with a typed title: Keep editing stays, Discard closes', async () => {
      await render(NORMAL_FIELDS);
      page().chooseOne();
      page().setTitle('Heat');
      await stable();
      const asked = answerConfirmations('keep');
      backdrop.next(new MouseEvent('click'));
      expect(asked.mock.calls[0][1]).toMatchObject({ data: { title: 'Discard this entry?', safe: 'keep' } });
      expect(ref.close).not.toHaveBeenCalled();
      asked.mockImplementation((() => ({ afterClosed: () => of('discard') })) as never);
      keys.next(new KeyboardEvent('keydown', { key: 'Escape', cancelable: true }));
      expect(ref.close).toHaveBeenCalledWith();
      vi.restoreAllMocks();
    });

    it('asks "Discard this collection?" once the New collection step has a name', async () => {
      await render(NORMAL_FIELDS);
      page().chooseCollection();
      await stable();
      http.match('/api/collections').forEach((r) => r.flush([]));
      const name = el().querySelector('app-collection-form input[name=name]') as HTMLInputElement;
      name.value = 'Phase 1';
      name.dispatchEvent(new Event('input'));
      await stable();
      const asked = answerConfirmations('keep');
      backdrop.next(new MouseEvent('click'));
      expect(asked.mock.calls[0][1]).toMatchObject({
        data: { title: 'Discard this collection?', message: 'Phase 1 is not created yet.' },
      });
      expect(ref.close).not.toHaveBeenCalled();
      vi.restoreAllMocks();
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

    it('Add by hand has the step bar at step 3 and goes on to the Preview; Back finds the form as it was (step 28.17)', async () => {
      await render(NORMAL_FIELDS);
      page().setTitle('Heat');
      page().skipTmdb();
      await stable();
      expect(el().querySelector('ol.steps li[aria-current=step]')?.getAttribute('data-step')).toBe('check');
      expect(heading().textContent).toBe('Add by hand');
      page().manualToPreview({ type: 'MOVIE', title: 'Heat', releaseDate: '1995-12-15', status: 'WATCHED' }, null);
      await stable();
      expect(page().step()).toBe('preview');
      expect(el().querySelector('ol.steps li[aria-current=step]')?.getAttribute('data-step')).toBe('preview');
      expect(el().querySelector('app-add-preview')?.textContent).toContain('Heat');
      expect((el().querySelector('app-add-preview button.create') as HTMLButtonElement).textContent?.trim()).toBe('Create');
      expect(el().querySelector('.manual-step.offstage')).not.toBeNull();
      expect(el().querySelector('.attribution')).toBeNull();
      (el().querySelector('app-add-preview button.back') as HTMLButtonElement).click();
      await stable();
      expect(page().step()).toBe('manual');
      expect(el().querySelector('.manual-step.offstage')).toBeNull();
      expect((el().querySelector('[data-row=title] input') as HTMLInputElement).value).toBe('Heat');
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

describe('AddPage as a wizard (step 28.10)', () => {
  let fixture: ComponentFixture<AddPage>;
  let http: HttpTestingController;
  let data: AddDialogData = {};
  const ref = { close: vi.fn() };

  beforeEach(() => {
    data = {};
    ref.close.mockClear();
    TestBed.configureTestingModule({
      imports: [AddPage],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MatDialogRef, useValue: ref },
        { provide: MAT_DIALOG_DATA, useFactory: () => data },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => cleanUp(http));

  const BUILD_UP = { needsRounds: true, canRank: true, unranked: 2 };

  function col(id: string, name: string, memberCount = 2, parentIds: string[] = [], extra: Record<string, unknown> = {}): Collection {
    return { id, name, parentIds, topLevel: parentIds.length === 0, memberCount, childCount: 0, entryCount: memberCount, ...extra };
  }
  const MARVEL = col('c0', 'Marvel', 3);
  const PHASE = col('c1', 'Phase 1', 3, ['c0']);
  const LOKI = col('c2', 'Loki series', 2);

  function match(id: string, title: string): SimilarEntry {
    return { id, type: 'MOVIE', title, year: 2011, watching: false, sameTmdbId: false };
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const page = () => fixture.componentInstance;
  const stable = async () => {
    fixture.detectChanges();
    await fixture.whenStable();
  };
  const button = (selector: string) => el().querySelector(selector) as HTMLButtonElement;
  const heading = () => el().querySelector('.step-pane .step-heading')?.textContent?.trim();
  const fill = () =>
    fixture.debugElement.query((d) => d.componentInstance instanceof CollectionFillComponent)
      .componentInstance as CollectionFillComponent;
  const chosenNames = () => [...el().querySelectorAll('.chosen-item .chosen-name')].map((n) => n.textContent?.trim());
  const leaveOut = (id: string) => button(`.chosen-item[data-id="${id}"] .leave-out`);

  async function open(start: AddDialogData = {}, fields: FieldDef[] = NORMAL_FIELDS, collections: Collection[] = []) {
    data = start;
    fixture = TestBed.createComponent(AddPage);
    fixture.detectChanges();
    http.expectOne('/api/fields').flush(fields);
    // the session's collections are read when the dialog opens (Fill reads them with its collection instead)
    if (start.start !== 'fill') http.expectOne('/api/collections').flush(collections);
    await stable();
  }

  /** The New collection step: types the name and submits the form. */
  async function nameAndNext(name: string) {
    const input = el().querySelector('.collection-step input[name="name"]') as HTMLInputElement;
    input.value = name;
    input.dispatchEvent(new Event('input'));
    await stable();
    button('.collection-step button.submit').click();
    await stable();
  }

  /** A choice of "A collection", its list loaded, then the name and Next: Fill for a new collection. */
  async function toNewFill(name = 'Phase 1', list: Collection[] = [MARVEL, LOKI]) {
    await open({}, NORMAL_FIELDS, list);
    button('.choice-collection').click();
    await stable();
    await nameAndNext(name);
  }

  /** Fill for an existing collection: the list and the detail load together. */
  async function toExistingFill() {
    await open({ start: 'fill', collection: PHASE });
    flushTarget();
    await stable();
  }
  function flushTarget(target: Collection = PHASE, entryIds: string[] = ['e1'], list: Collection[] = [MARVEL, PHASE, LOKI]) {
    http.expectOne('/api/collections').flush(list);
    http.expectOne(`/api/collections/${target.id}`).flush({ collection: target, parents: [], children: [], entryIds });
  }

  /** The library search of Fill, answered with `items`. */
  function search(text: string, items = [normalEntry('e1', 'Thor'), normalEntry('e2', 'Thor 2')]) {
    page().fillSearch(text);
    const req = http.expectOne('/api/entries/search');
    expect(req.request.body).toMatchObject({ filter: { field: 'title', cmp: 'CONTAINS', value: text }, size: 10 });
    req.flush(entryPage(items));
  }

  /** Add by hand with a title, then Create (the request is left to the caller). */
  async function createByHand(title: string, extra: Record<string, unknown> = {}) {
    page().setTitle(title);
    page().skipTmdb();
    await stable();
    page().create({ type: 'MOVIE', title, ...extra });
  }

  /** Answers the next request of an async run (Done, Create collection) once it is sent (step 28.16). */
  async function next(matchUrl: string | ((r: HttpRequest<unknown>) => boolean), body: unknown, opts?: { status: number; statusText: string }) {
    const req = await vi.waitFor(() => http.expectOne(matchUrl as never));
    req.flush(body as never, opts);
    return req;
  }

  describe('the choice', () => {
    it('opens at "What do you want to add?" with three choices, without the step bar or a mode line', async () => {
      await open();
      expect(page().step()).toBe('choice');
      // step 28.17: the question is the dialog's title, with no step heading below it
      expect(el().querySelector('h2.dialog-title')?.textContent?.trim()).toBe('What do you want to add?');
      expect(el().querySelector('.choice-step .step-heading')).toBeNull();
      expect([...el().querySelectorAll('.choice .choice-name')].map((n) => n.textContent?.trim())).toEqual([
        'One entry',
        'Several entries',
        'A collection',
      ]);
      expect(el().querySelector('.choice-several .choice-hint')?.textContent).toContain('one after another');
      expect(el().querySelector('.steps')).toBeNull();
      expect(el().querySelector('.mode-line')).toBeNull();
    });

    it('One entry runs the entry steps (step bar, no line); Back on Title returns to the choice', async () => {
      await open();
      button('.choice-one').click();
      await stable();
      expect(page().step()).toBe('title');
      expect(heading()).toBe('Which movie or series?');
      expect(el().querySelector('.steps')).not.toBeNull();
      expect(el().querySelector('.mode-line')).toBeNull();
      button('.back-to-choice').click();
      await stable();
      expect(page().step()).toBe('choice');
    });

    it('closing at the choice closes without a result', async () => {
      await open();
      button('.add-close').click();
      expect(ref.close).toHaveBeenCalledWith();
      expect(page().outcome()).toBeUndefined();
    });
  });

  describe('Several entries', () => {
    it('step 28.16: Create only lists the entry (no request); Done creates them oldest first and closes', async () => {
      await open();
      button('.choice-several').click();
      await stable();
      const line = el().querySelector('.mode-line');
      expect(line?.textContent?.trim()).toBe('Adding several entries');
      expect(line?.getAttribute('role')).toBe('note');
      page().setType('SERIES');
      await createByHand('Thor', { releaseDate: '1995-01-01' });
      http.expectNone('/api/entries');
      await stable();
      expect(page().step()).toBe('title');
      expect(page().title()).toBe('');
      expect(page().type()).toBe('SERIES');
      expect(el().querySelector('.added-status')).toBeNull();
      expect(el().querySelector('.back-to-choice')).toBeNull();
      await createByHand('Loki');
      await stable();
      expect([...el().querySelectorAll('.added-item .added-title')].map((t) => t.textContent?.trim())).toEqual(['Loki', 'Thor']);
      expect(el().querySelector('.added-item:last-child .added-meta')?.textContent).toContain('1995');
      expect(el().querySelector('.added-count')?.textContent?.trim()).toBe('2');
      // Done sits in the action row, not under the list
      expect(el().querySelector('.title-step .actions .done')).not.toBeNull();
      expect(el().querySelector('.added .done')).toBeNull();
      button('.title-step .actions .done').click();
      const first = await next('/api/entries', normalEntry('e1', 'Thor'));
      expect(first.request.body).toMatchObject({ title: 'Thor' });
      const second = await next('/api/entries', normalEntry('e2', 'Loki'));
      expect(second.request.body).toMatchObject({ title: 'Loki' });
      await vi.waitFor(() => expect(ref.close).toHaveBeenCalledWith({ changed: true }));
    });

    it('× leaves an entry out; a refused create stays with its error, the rest is created', async () => {
      await open();
      button('.choice-several').click();
      await stable();
      await createByHand('Thor');
      await createByHand('Loki');
      await createByHand('Hulk');
      await stable();
      button('.added-item[data-key="new-2"] .remove-added').click();
      await stable();
      expect([...el().querySelectorAll('.added-title')].map((t) => t.textContent?.trim())).toEqual(['Hulk', 'Thor']);
      button('.title-step .actions .done').click();
      await next('/api/entries', { errors: { title: 'is too long' } }, { status: 400, statusText: 'Bad Request' });
      await next('/api/entries', normalEntry('e3', 'Hulk'));
      await vi.waitFor(() => expect(el().querySelectorAll('.added-item').length).toBe(1));
      await stable();
      expect(el().querySelector('.added-item .added-title')?.textContent?.trim()).toBe('Thor');
      expect(el().querySelector('.added-item .added-error')?.textContent).toContain('is too long');
      expect(ref.close).not.toHaveBeenCalled();
      expect(page().outcome()).toEqual({ changed: true });
    });

    it('each row shows its collections as pills: two in full, from three the first two and "+n more"', async () => {
      await open({}, NORMAL_FIELDS, [MARVEL, PHASE, LOKI]);
      button('.choice-several').click();
      await stable();
      await createByHand('Thor', { collectionIds: ['c0'] });
      await createByHand('Loki', { collectionIds: ['c0', 'c1', 'c2'] });
      await stable();
      const pills = (key: string) => [...el().querySelectorAll(`.added-item[data-key="${key}"] .pill`)].map((p) => p.textContent?.trim());
      expect(pills('new-1')).toEqual(['Marvel']);
      // step 28.17: the pills sit in the row itself, after its text and before the ×
      const pillList = el().querySelector('.added-item[data-key="new-1"] > .pills');
      expect(pillList?.previousElementSibling?.classList).toContain('added-text');
      expect(pillList?.nextElementSibling?.classList).toContain('remove-added');
      expect(pills('new-2')).toEqual(['Marvel', 'Phase 1', '+1 more']);
      expect(page()['pills'](['A', 'B'])).toEqual(['A', 'B']);
    });

    it('the duplicate check also looks at the pending entries', async () => {
      await open();
      button('.choice-several').click();
      await stable();
      await createByHand('The Lord of the Rings');
      page().backToTitle();
      page().setTitle('lord of the rings');
      page().checkTitle();
      http.expectOne((r) => r.url === '/api/entries/similar').flush([]);
      await stable();
      expect(el().querySelector('.pending-duplicates')?.textContent).toContain('Already in this list: The Lord of the Rings (Movie');
      expect(button('.next').textContent?.trim()).toBe('This is a new entry');
      expect(page().step()).toBe('title');
    });

    it('Add by hand’s Cancel goes back to Title, not out of the dialog', async () => {
      await open();
      button('.choice-several').click();
      await stable();
      page().skipTmdb();
      await stable();
      page().cancelManual();
      await stable();
      expect(page().step()).toBe('title');
      expect(ref.close).not.toHaveBeenCalled();
    });

    it('closing with pending entries asks: Keep adding stays, Create them creates, Discard closes without creating', async () => {
      await open();
      button('.choice-several').click();
      await stable();
      await createByHand('Thor');
      await stable();
      const asked = answerConfirmations('keep');
      button('.add-close').click();
      expect(asked.mock.calls[0][1]).toMatchObject({
        data: { title: 'Close without creating them?', items: ['Thor'], safe: 'keep' },
      });
      expect((asked.mock.calls[0][1] as { data: { answers: { label: string }[] } }).data.answers.map((a) => a.label)).toEqual([
        'Create them',
        'Discard',
        'Keep adding',
      ]);
      expect(ref.close).not.toHaveBeenCalled();
      asked.mockImplementation((() => ({ afterClosed: () => of('create') })) as never);
      button('.add-close').click();
      await next('/api/entries', normalEntry('e1', 'Thor'));
      await vi.waitFor(() => expect(ref.close).toHaveBeenCalledWith({ changed: true }));
    });

    it('Discard closes without creating anything', async () => {
      await open();
      button('.choice-several').click();
      await stable();
      await createByHand('Thor');
      answerConfirmations('discard');
      button('.add-close').click();
      http.expectNone('/api/entries');
      expect(ref.close).toHaveBeenCalledWith();
    });

    it('a series whose watchthrough could not start stays listed with the U7 note; the next Done closes', async () => {
      await open();
      button('.choice-several').click();
      await stable();
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      page().setTitle('Dark');
      page().skipTmdb();
      await stable();
      page().create({ type: 'SERIES', title: 'Dark', status: 'WANT_TO_WATCH' }, { currentSeason: 1, currentEpisode: 1 });
      http.expectNone('/api/ranking/status');
      await stable();
      button('.title-step .actions .done').click();
      await next('/api/ranking/status', BUILD_UP);
      await next('/api/entries', { ...normalEntry('e1', 'Dark'), type: 'SERIES', status: 'WANT_TO_WATCH' });
      await next((r) => r.url.endsWith('/watchthroughs'), { message: 'nope' }, { status: 500, statusText: 'Server Error' });
      await vi.waitFor(() => expect(el().querySelector('.added-item .start-note')).not.toBeNull());
      await stable();
      const note = el().querySelector('.added-item .start-note');
      expect(note?.getAttribute('role')).toBe('alert');
      expect(note?.textContent).toContain('Start it on its page.');
      expect(el().querySelector('.added-item .remove-added')).toBeNull();
      expect(navigate).not.toHaveBeenCalled();
      expect(ref.close).not.toHaveBeenCalled();
      // the start failed: the series is not eligible, so no ranking run is handed over
      await page().done();
      expect(ref.close).toHaveBeenCalledWith({ changed: true });
    });

    it('defers the ranking: one status read before the first eligible create, every eligible entry handed over', async () => {
      await open();
      button('.choice-several').click();
      await stable();
      await createByHand('Thor', { status: 'WATCHED', lastWatchedOn: '2026-11-01' });
      await createByHand('Loki');
      await createByHand('Hulk', { status: 'WATCHED', lastWatchedOn: '2026-11-02' });
      http.expectNone('/api/ranking/status');
      await stable();
      button('.title-step .actions .done').click();
      await next('/api/ranking/status', BUILD_UP);
      await next('/api/entries', { ...normalEntry('e1', 'Thor'), unranked: true });
      await next('/api/entries', normalEntry('e2', 'Loki'));
      await next('/api/entries', { ...normalEntry('e3', 'Hulk'), unranked: true });
      http.expectNone('/api/ranking/status');
      await vi.waitFor(() =>
        expect(ref.close).toHaveBeenCalledWith({ rankingRun: { entryIds: ['e1', 'e3'], before: BUILD_UP }, changed: true }),
      );
    });
  });

  describe('A collection: the New collection step', () => {
    it('from the choice: Back returns to the choice; Next keeps the values and opens Fill', async () => {
      await open({}, NORMAL_FIELDS, [MARVEL]);
      button('.choice-collection').click();
      await stable();
      expect(heading()).toBe('New collection');
      expect(el().querySelector('.steps')).toBeNull();
      expect(button('.collection-step button.cancel').textContent?.trim()).toBe('Back');
      button('.collection-step button.cancel').click();
      await stable();
      expect(page().step()).toBe('choice');
      button('.choice-collection').click();
      await stable();
      http.expectNone('/api/collections'); // loaded once
      await nameAndNext('Phase 1');
      expect(page().step()).toBe('fill');
      expect(heading()).toBe('Fill Phase 1');
      button('.fill-back').click();
      await stable();
      expect(page().step()).toBe('collection');
      expect((el().querySelector('.collection-step input[name="name"]') as HTMLInputElement).value).toBe('Phase 1');
    });

    it('an empty name is refused in the browser', async () => {
      await open({}, NORMAL_FIELDS, []);
      button('.choice-collection').click();
      await stable();
      await nameAndNext('  ');
      expect(page().step()).toBe('collection');
      expect(el().querySelector('[data-error-for="name"]')).not.toBeNull();
    });

    it('+ New collection starts here: its Back reads Cancel and closes without a result', async () => {
      await open({ start: 'collection' }, NORMAL_FIELDS, [MARVEL]);
      await stable();
      expect(page().step()).toBe('collection');
      expect(page().mode()).toBe('collection');
      expect(button('.collection-step button.cancel').textContent?.trim()).toBe('Cancel');
      button('.collection-step button.cancel').click();
      expect(ref.close).toHaveBeenCalledWith();
    });

    it('New sub-collection… presets the parent; Create collection sends it', async () => {
      await open({ start: 'collection', parent: MARVEL }, NORMAL_FIELDS, [MARVEL, LOKI]);
      await stable();
      expect(el().querySelector('.collection-step .in-parent')?.textContent?.trim()).toBe('Marvel');
      await nameAndNext('Phase 1');
      expect(fill().exclude()).toEqual(['c0']);
      page().fillPickCollection(LOKI);
      await stable();
      button('.create-collection').click();
      const create = http.expectOne((r) => r.method === 'POST' && r.url === '/api/collections');
      expect(create.request.body).toEqual({ name: 'Phase 1', parentIds: ['c0'], childIds: ['c2'] });
      create.flush(col('c9', 'Phase 1', 1, ['c0']));
      expect(ref.close).toHaveBeenCalledWith({ collection: { id: 'c9', name: 'Phase 1' } });
    });

    it.runIf(!FULL_BUILD)('the normal build has no Hidden switch', async () => {
      await open({ start: 'collection', parent: MARVEL }, NORMAL_FIELDS, [MARVEL]);
      await stable();
      expect(el().querySelector('.hide-toggle')).toBeNull();
    });

    it.runIf(FULL_BUILD)('full build: New sub-collection… presets and locks the Hidden switch from the parent', async () => {
      const secret = col('h0', 'Secret', 1, [], { hidden: true });
      await open({ start: 'collection', parent: secret }, NORMAL_FIELDS, [MARVEL, secret]);
      await stable();
      const toggle = el().querySelector('.hide-toggle button[role=switch]') as HTMLButtonElement;
      expect(toggle.getAttribute('aria-checked')).toBe('true');
      expect(toggle.disabled).toBe(true);
      await nameAndNext('Deeper');
      page().fillPickCollection(col('h1', 'Other secret', 1, [], { hidden: true }));
      await stable();
      button('.create-collection').click();
      const create = http.expectOne((r) => r.method === 'POST' && r.url === '/api/collections');
      expect(create.request.body).toMatchObject({ hidden: true, name: 'Deeper', parentIds: ['h0'] });
      create.flush(col('h9', 'Deeper', 1, ['h0'], { hidden: true }));
    });

    it.runIf(FULL_BUILD)('full build: a plain New collection starts normal, with the switch free', async () => {
      await open({ start: 'collection' }, NORMAL_FIELDS, [MARVEL]);
      await stable();
      const toggle = el().querySelector('.hide-toggle button[role=switch]') as HTMLButtonElement;
      expect(toggle.getAttribute('aria-checked')).toBe('false');
      expect(toggle.disabled).toBe(false);
    });
  });

  describe('Fill for a new collection', () => {
    it('Create collection is disabled with its reason until something is chosen', async () => {
      await toNewFill();
      const create = button('.create-collection');
      expect(create.disabled).toBe(true);
      const reason = el().querySelector('.create-reason');
      expect(reason?.textContent?.trim()).toBe('Choose at least one entry or collection.');
      expect(create.getAttribute('aria-describedby')).toBe(reason?.id);
      page().fillPickCollection(LOKI);
      await stable();
      expect(button('.create-collection').disabled).toBe(false);
      expect(el().querySelector('.create-reason')).toBeNull();
    });

    it('chooses from the library and collections, leaves out with ×, and creates with one POST', async () => {
      await toNewFill();
      search('Thor');
      await stable();
      expect(el().querySelectorAll('.result').length).toBe(2);
      (el().querySelector('.result[data-id="e1"] .result-check') as HTMLInputElement).click();
      await stable();
      expect(button('.choose').textContent?.trim()).toBe('Choose 1');
      button('.choose').click();
      await stable();
      expect(el().querySelector('.result[data-id="e1"] .already-in')?.textContent?.trim()).toBe('Chosen');
      page().fillPickCollection(LOKI);
      await stable();
      expect(chosenNames()).toEqual(['Loki series', 'Thor']);
      expect(fill().taken()).toEqual(['c2']);
      expect(leaveOut('e1').getAttribute('aria-label')).toBe('Leave out Thor');
      leaveOut('e1').click();
      await stable();
      expect(chosenNames()).toEqual(['Loki series']);
      (el().querySelector('.result[data-id="e2"] .result-check') as HTMLInputElement).click();
      await stable();
      button('.choose').click();
      await stable();
      http.expectNone((r) => r.url.startsWith('/api/collections'));
      button('.create-collection').click();
      const create = http.expectOne((r) => r.method === 'POST' && r.url === '/api/collections');
      expect(create.request.body).toEqual({ name: 'Phase 1', entryIds: ['e2'], childIds: ['c2'] });
      create.flush(col('c9', 'Phase 1', 2));
      expect(ref.close).toHaveBeenCalledWith({ collection: { id: 'c9', name: 'Phase 1' } });
    });

    it('a 400 for the form goes back to the New collection step; one for a member stays on Fill and names it', async () => {
      await toNewFill();
      page().fillPickCollection(LOKI);
      await stable();
      button('.create-collection').click();
      http
        .expectOne((r) => r.method === 'POST' && r.url === '/api/collections')
        .flush({ errors: { name: 'is too long' } }, { status: 400, statusText: 'Bad Request' });
      await stable();
      expect(page().step()).toBe('collection');
      expect(el().querySelector('[data-error-for="name"]')?.textContent).toContain('is too long');
      button('.collection-step button.submit').click();
      await stable();
      expect(page().step()).toBe('fill');
      expect(chosenNames()).toEqual(['Loki series']);
      button('.create-collection').click();
      http
        .expectOne((r) => r.method === 'POST' && r.url === '/api/collections')
        .flush({ errors: { 'childIds[0]': 'is not there' } }, { status: 400, statusText: 'Bad Request' });
      await stable();
      expect(page().step()).toBe('fill');
      expect(el().querySelector('.fill-error[role=alert]')?.textContent?.trim()).toBe('Loki series is not there.');
      expect(ref.close).not.toHaveBeenCalled();
    });

    it('Add a new entry runs in collection mode and comes back as a pending member; nothing is created before Create collection', async () => {
      await toNewFill();
      button('.new-entry').click();
      await stable();
      expect(page().step()).toBe('title');
      expect(el().querySelector('.mode-line')?.textContent?.trim()).toBe('Adding to Phase 1');
      expect(button('.back-to-fill').textContent?.trim()).toBe('Back to Phase 1');
      expect(el().querySelector('.back-to-choice')).toBeNull();
      await createByHand('Thor');
      http.expectNone('/api/entries');
      await stable();
      expect(page().step()).toBe('fill');
      expect(chosenNames()).toEqual(['Thor']);
      expect(el().querySelector('.chosen-item .new')?.textContent).toContain('new');
      const asked = answerConfirmations('discard');
      button('.add-close').click();
      expect(asked.mock.calls[0][1]).toMatchObject({
        data: { message: 'Closing now does not create the collection "Phase 1" or these new entries:', items: ['Thor'] },
      });
      http.expectNone((r) => r.method === 'POST');
      expect(ref.close).toHaveBeenCalledWith();
    });

    it('Create collection creates the new entries first, then the collection with every member', async () => {
      await toNewFill();
      page().fillPickCollection(LOKI);
      page().fillNewEntry();
      await createByHand('Thor');
      await stable();
      button('.create-collection').click();
      const entry = await next('/api/entries', normalEntry('e5', 'Thor'));
      expect(entry.request.body.collectionIds).toBeUndefined();
      const post = await next((r) => r.method === 'POST' && r.url === '/api/collections', col('c9', 'Phase 1', 2));
      expect(post.request.body).toEqual({ name: 'Phase 1', entryIds: ['e5'], childIds: ['c2'] });
      await vi.waitFor(() => expect(ref.close).toHaveBeenCalledWith({ collection: { id: 'c9', name: 'Phase 1' } }));
    });

    it('a new entry that fails keeps its error and the collection waits; the next Create collection only makes what is missing', async () => {
      await toNewFill();
      page().fillNewEntry();
      await createByHand('Thor');
      page().fillNewEntry();
      await createByHand('Loki');
      await stable();
      button('.create-collection').click();
      await next('/api/entries', normalEntry('e5', 'Thor'));
      await next('/api/entries', { errors: { title: 'is too long' } }, { status: 400, statusText: 'Bad Request' });
      await vi.waitFor(() => expect(page().busy()).toBe(false));
      await stable();
      http.expectNone((r) => r.method === 'POST' && r.url === '/api/collections');
      expect(el().querySelector('.chosen-item[data-id="new-2"] .item-error')?.textContent).toContain('is too long');
      expect(el().querySelector('.chosen-item[data-id="e5"] .made')).not.toBeNull();
      expect(el().querySelector('.fill-error')?.textContent).toContain('the collection waits');
      leaveOut('new-2').click();
      await stable();
      button('.create-collection').click();
      http.expectNone('/api/entries');
      http.expectOne((r) => r.method === 'POST' && r.url === '/api/collections').flush(col('c9', 'Phase 1', 1));
      expect(ref.close).toHaveBeenCalledWith({ collection: { id: 'c9', name: 'Phase 1' } });
    });

    it('"Back to Phase 1" and Add by hand’s Cancel return to Fill', async () => {
      await toNewFill();
      page().fillNewEntry();
      await stable();
      button('.back-to-fill').click();
      await stable();
      expect(page().step()).toBe('fill');
      page().fillNewEntry();
      page().skipTmdb();
      await stable();
      page().cancelManual();
      await stable();
      expect(page().step()).toBe('fill');
    });

    it('the duplicate note offers "Add it to Phase 1"; a chosen match reads "Already chosen for Phase 1"', async () => {
      await toNewFill();
      page().fillNewEntry();
      page().setTitle('Thor');
      page().checkTitle();
      http.expectOne((r) => r.url === '/api/entries/similar').flush([match('e1', 'Thor'), match('e3', 'Thor 3')]);
      await stable();
      const add = button('.duplicates .match[data-id="e3"] .add-to-collection');
      expect(add.textContent).toContain('Add it to Phase 1');
      add.click();
      await stable();
      expect(page().step()).toBe('fill');
      expect(chosenNames()).toEqual(['Thor 3']);
      page().fillNewEntry();
      page().setTitle('Thor');
      page().checkTitle();
      http.expectOne((r) => r.url === '/api/entries/similar').flush([match('e1', 'Thor'), match('e3', 'Thor 3')]);
      await stable();
      expect(el().querySelector('.duplicates .match[data-id="e3"] .already-in')?.textContent?.trim()).toBe(
        'Already chosen for Phase 1',
      );
      expect(el().querySelector('.duplicates .match[data-id="e3"] .add-to-collection')).toBeNull();
      expect(el().querySelector('.duplicates .match[data-id="e1"] .add-to-collection')).not.toBeNull();
    });

    it('Several entries has no "Add it to" action on the duplicate note', async () => {
      await open();
      button('.choice-several').click();
      await stable();
      page().setTitle('Thor');
      page().checkTitle();
      http.expectOne((r) => r.url === '/api/entries/similar').flush([match('e1', 'Thor')]);
      await stable();
      expect(el().querySelector('.duplicates .match')).not.toBeNull();
      expect(el().querySelector('.duplicates .add-to-collection')).toBeNull();
    });

    it('collection mode defers the ranking too and hands it over with the new collection', async () => {
      await toNewFill();
      page().fillNewEntry();
      await createByHand('Thor', { status: 'WATCHED', lastWatchedOn: '2026-11-01' });
      http.expectNone('/api/ranking/status');
      await stable();
      button('.create-collection').click();
      await next('/api/ranking/status', BUILD_UP);
      await next('/api/entries', { ...normalEntry('e5', 'Thor'), unranked: true });
      await next((r) => r.method === 'POST' && r.url === '/api/collections', col('c9', 'Phase 1', 1));
      await vi.waitFor(() =>
        expect(ref.close).toHaveBeenCalledWith({
          rankingRun: { entryIds: ['e5'], before: BUILD_UP },
          collection: { id: 'c9', name: 'Phase 1' },
        }),
      );
    });

    it.runIf(!FULL_BUILD)('the normal build offers every entry and collection', async () => {
      await toNewFill('Phase 1', [MARVEL, LOKI]);
      expect(fill().collections().map((c) => c.id)).toEqual(['c0', 'c2']);
      search('Thor');
      await stable();
      expect(el().querySelectorAll('.result').length).toBe(2);
    });

    it.runIf(FULL_BUILD)('full build: a normal collection is offered no hidden entry or collection', async () => {
      const secret = col('h0', 'Secret', 1, [], { hidden: true });
      await toNewFill('Phase 1', [MARVEL, secret]);
      expect(fill().collections().map((c) => c.id)).toEqual(['c0']);
      search('Thor', [fullEntry('e1', 'Thor', true), fullEntry('e2', 'Thor 2', false)]);
      await stable();
      expect([...el().querySelectorAll('.result')].map((r) => r.getAttribute('data-id'))).toEqual(['e2']);
      page().fillNewEntry();
      await createByHand('Hidden Thor', { hidden: true });
      http.expectNone('/api/entries');
      await stable();
      expect(page().step()).toBe('fill');
      expect(chosenNames()).toEqual([]);
      expect(el().querySelector('.fill-error')?.textContent).toContain('Hidden Thor is hidden; only a hidden collection can hold it.');
    });

    it.runIf(FULL_BUILD)('full build: a hidden collection is offered hidden collections and every entry', async () => {
      const secret = col('h0', 'Secret', 1, [], { hidden: true });
      await open({ start: 'collection', parent: secret }, NORMAL_FIELDS, [MARVEL, secret, col('h1', 'Other secret', 1, [], { hidden: true })]);
      await stable();
      await nameAndNext('Deeper');
      expect(fill().collections().map((c) => c.id)).toEqual(['h0', 'h1']);
      search('Thor', [fullEntry('e1', 'Thor', true), fullEntry('e2', 'Thor 2', false)]);
      await stable();
      expect(el().querySelectorAll('.result').length).toBe(2);
    });
  });

  describe('Fill for an existing collection', () => {
    it('starts at "Add to Phase 1"; rows already in show "Already in Phase 1"; Add only lists them until Done', async () => {
      await toExistingFill();
      expect(page().step()).toBe('fill');
      expect(heading()).toBe('Add to Phase 1');
      expect(el().querySelector('.mode-line')).toBeNull();
      expect(el().querySelector('.create-collection')).toBeNull();
      search('Thor');
      await stable();
      expect(el().querySelector('.result[data-id="e1"] .already-in')?.textContent?.trim()).toBe('Already in Phase 1');
      expect(el().querySelector('.result[data-id="e1"] .result-check')).toBeNull();
      (el().querySelector('.result[data-id="e2"] .result-check') as HTMLInputElement).click();
      await stable();
      expect(button('.choose').textContent?.trim()).toBe('Add 1');
      button('.choose').click();
      http.expectNone((r) => r.method === 'POST');
      await stable();
      expect(el().querySelector('.chosen-part .part-heading')?.textContent).toContain('To add');
      expect(chosenNames()).toEqual(['Thor 2']);
      expect(leaveOut('e2').getAttribute('aria-label')).toBe('Leave out Thor 2');
      button('.fill .done').click();
      const add = await next((r) => r.method === 'POST' && r.url === '/api/collections/c1/entries', null);
      expect(add.request.body).toEqual({ entryIds: ['e2'] });
      await vi.waitFor(() => expect(ref.close).toHaveBeenCalledWith({ changed: true }));
    });

    it('Done: new entries into the collection, then the bulk add, then the child links; a refused one stays with its error', async () => {
      await toExistingFill();
      page().fillNewEntry();
      await stable();
      expect(el().querySelector('.mode-line')?.textContent?.trim()).toBe('Adding to Phase 1');
      await createByHand('Loki');
      http.expectNone('/api/entries');
      page().fillChoose([normalEntry('e2', 'Thor 2')]);
      page().fillPickCollection(LOKI);
      await stable();
      expect(chosenNames()).toEqual(['Loki series', 'Thor 2', 'Loki']);
      button('.fill .done').click();
      const created = await next('/api/entries', normalEntry('e4', 'Loki'));
      expect(created.request.body.collectionIds).toEqual(['c1']);
      await next((r) => r.method === 'POST' && r.url === '/api/collections/c1/entries', null);
      await next(
        (r) => r.method === 'PUT' && r.url === '/api/collections/c1/children/c2',
        { errors: { child: 'would put the collection inside itself' } },
        { status: 400, statusText: 'Bad Request' },
      );
      flushTarget(PHASE, ['e1', 'e2', 'e4']);
      await vi.waitFor(() => expect(page().busy()).toBe(false));
      await stable();
      expect(chosenNames()).toEqual(['Loki series']);
      expect(el().querySelector('.chosen-item .item-error')?.textContent).toContain('Loki series would put the collection inside itself.');
      expect(ref.close).not.toHaveBeenCalled();
      expect(page().outcome()).toEqual({ changed: true });
    });

    it('a refused new entry names the collection; the duplicate action only chooses the match', async () => {
      await toExistingFill();
      page().fillNewEntry();
      page().setTitle('Thor');
      page().checkTitle();
      http.expectOne((r) => r.url === '/api/entries/similar').flush([match('e1', 'Thor'), match('e3', 'Thor 3')]);
      await stable();
      expect(el().querySelector('.duplicates .match[data-id="e1"] .already-in')?.textContent?.trim()).toBe('Already in Phase 1');
      button('.duplicates .match[data-id="e3"] .add-to-collection').click();
      http.expectNone((r) => r.method === 'PUT');
      await stable();
      expect(page().step()).toBe('fill');
      page().fillNewEntry();
      await createByHand('Loki');
      await stable();
      button('.fill .done').click();
      await next('/api/entries', { errors: { 'collectionIds[0]': 'is not a collection' } }, { status: 400, statusText: 'Bad Request' });
      await next((r) => r.method === 'POST' && r.url === '/api/collections/c1/entries', null);
      flushTarget(PHASE, ['e1', 'e3']);
      await vi.waitFor(() => expect(page().busy()).toBe(false));
      await stable();
      expect(el().querySelector('.chosen-item .item-error')?.textContent).toContain('Phase 1 is not a collection');
    });

    it('Add sub-collection: New sub-collection makes one inside this collection, pending until Done', async () => {
      await open({ start: 'fill', collection: PHASE, part: 'collections' });
      flushTarget();
      await stable();
      expect(el().querySelector('.new-part')).toBeNull();
      button('.collections-part .new-collection').click();
      await stable();
      expect(page().step()).toBe('collection');
      expect(el().querySelector('.collection-step .in-parent')?.textContent?.trim()).toBe('Phase 1');
      await nameAndNext('Phase 1b');
      expect(page().step()).toBe('fill');
      expect(el().querySelector('.new-part')).not.toBeNull();
      page().fillPickCollection(LOKI);
      page().fillNewEntry();
      await createByHand('Loki');
      await stable();
      button('.create-collection').click();
      http.expectNone((r) => r.method === 'POST');
      await stable();
      expect(heading()).toBe('Add to Phase 1');
      expect(chosenNames()).toEqual(['Phase 1b']);
      button('.fill .done').click();
      const entry = await next('/api/entries', normalEntry('e7', 'Loki'));
      expect(entry.request.body.collectionIds).toBeUndefined();
      const post = await next((r) => r.method === 'POST' && r.url === '/api/collections', col('c8', 'Phase 1b', 2, ['c1']));
      expect(post.request.body).toEqual({ name: 'Phase 1b', parentIds: ['c1'], entryIds: ['e7'], childIds: ['c2'] });
      await vi.waitFor(() => expect(ref.close).toHaveBeenCalledWith({ changed: true }));
    });

    it('× leaves a pending one out; closing with pending ones asks first', async () => {
      await toExistingFill();
      page().fillPickCollection(LOKI);
      page().fillChoose([normalEntry('e2', 'Thor 2')]);
      await stable();
      leaveOut('c2').click();
      await stable();
      expect(chosenNames()).toEqual(['Thor 2']);
      const asked = answerConfirmations('keep');
      button('.add-close').click();
      expect(asked.mock.calls[0][1]).toMatchObject({ data: { message: 'Closing now adds nothing of this to Phase 1:', items: ['Thor 2'] } });
      expect(ref.close).not.toHaveBeenCalled();
      http.expectNone((r) => r.method !== 'GET');
    });

    it('closing without adding anything closes without a result', async () => {
      await toExistingFill();
      button('.add-close').click();
      expect(ref.close).toHaveBeenCalledWith();
    });

    it.runIf(FULL_BUILD)('full build: a normal collection’s duplicate note offers no action for a hidden match', async () => {
      await toExistingFill();
      page().fillNewEntry();
      page().setTitle('Thor');
      page().checkTitle();
      http
        .expectOne((r) => r.url === '/api/entries/similar')
        .flush([{ ...match('e8', 'Thor'), hidden: true }, match('e9', 'Thor 9')]);
      await stable();
      expect(el().querySelector('.duplicates .match[data-id="e8"] .add-to-collection')).toBeNull();
      expect(el().querySelector('.duplicates .match[data-id="e9"] .add-to-collection')).not.toBeNull();
    });
  });
});

describe('AddPage: the collections row in the entry steps (step 28.11)', () => {
  let fixture: ComponentFixture<AddPage>;
  let http: HttpTestingController;
  let data: AddDialogData = {};
  const ref = { close: vi.fn() };

  beforeEach(() => {
    ref.close.mockClear();
    TestBed.configureTestingModule({
      imports: [AddPage],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MatDialogRef, useValue: ref },
        { provide: MAT_DIALOG_DATA, useFactory: () => data },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => cleanUp(http));

  function col(id: string, name: string, parentIds: string[] = [], extra: Record<string, unknown> = {}): Collection {
    return { id, name, parentIds, topLevel: parentIds.length === 0, memberCount: 2, childCount: 0, entryCount: 2, ...extra };
  }
  const MARVEL = col('c0', 'Marvel');
  const PHASE = col('c1', 'Phase 1', ['c0']);
  const SECRET = col('h0', 'Secret', [], { hidden: true });
  const LIST = [MARVEL, PHASE];

  const el = () => fixture.nativeElement as HTMLElement;
  const page = () => fixture.componentInstance;
  const stable = async () => {
    fixture.detectChanges();
    await fixture.whenStable();
  };
  const button = (selector: string) => el().querySelector(selector) as HTMLButtonElement;
  const component = <T>(type: new (...args: never[]) => T): T =>
    fixture.debugElement.query((d) => d.componentInstance instanceof type)?.componentInstance as T;
  const row = () => el().querySelector('[data-row=collections]') as HTMLElement | null;
  const chips = () => [...el().querySelectorAll('[data-row=collections] .chip .chip-name')].map((c) => c.textContent?.trim());
  const rowError = () => el().querySelector('[data-row=collections] [data-error-for=collectionIds]')?.textContent?.trim();
  const summary = () => el().querySelector('[data-summary=collections] dd')?.textContent?.trim();

  /** Opens the dialog at the choice (the collections load with it) and picks One or Several entries. */
  async function open(choice: '.choice-one' | '.choice-several', fields: FieldDef[], list: Collection[] = LIST) {
    data = {};
    fixture = TestBed.createComponent(AddPage);
    fixture.detectChanges();
    http.expectOne('/api/fields').flush(fields);
    http.expectOne('/api/collections').flush(list);
    await stable();
    button(choice).click();
    await stable();
  }

  /** The names the row's picker offers for `text`. */
  async function offered(text: string): Promise<string[]> {
    const input = el().querySelector('[data-row=collections] .picker-input') as HTMLInputElement;
    input.focus();
    input.value = text;
    input.dispatchEvent(new Event('input'));
    await stable();
    return [...el().querySelectorAll('[data-row=collections] [role=option] .name')].map(
      (n) => n.getAttribute('data-name') ?? '',
    );
  }
  /** Types `text` into the row's picker and picks the collection named `name`. */
  async function choose(name: string, text = name) {
    await offered(text);
    const option = [...el().querySelectorAll<HTMLElement>('[data-row=collections] [role=option]')].find(
      (o) => o.querySelector('.name')?.getAttribute('data-name') === name,
    );
    expect(option).toBeDefined();
    option!.click();
    await stable();
  }

  /** Title → TMDB → pick Heat → Check (no duplicates). */
  async function toCheck(preview: TmdbValues = HEAT_PREVIEW) {
    page().setTitle('Heat');
    page().checkTitle();
    http.expectOne((r) => r.url === '/api/entries/similar').flush([]);
    http.expectOne((r) => r.url === '/api/tmdb/search').flush([HEAT_RESULT]);
    await stable();
    page().pick(HEAT_RESULT);
    http.expectOne((r) => r.url === '/api/entries/similar').flush([]);
    http.expectOne((r) => r.url === '/api/tmdb/preview').flush(preview);
    await stable();
  }
  async function toPreview() {
    expect(component(TmdbCheckComponent).submit()).toBe(true);
    await stable();
    expect(page().step()).toBe('preview');
  }
  function createRequest() {
    http.match('/api/ranking/status').forEach((r) => r.flush({ needsRounds: true, canRank: true, unranked: 2 }));
    return http.expectOne((r) => r.method === 'POST' && r.url === '/api/entries');
  }

  /** Add by hand with every needed field answered, so Create sends. */
  async function byHand(title = 'Heat') {
    page().setTitle(title);
    page().skipTmdb();
    await stable();
    const form = component(EntryFormComponent);
    for (const key of ['originalTitle', 'description', 'releaseDate', 'runtimeMinutes', 'seriesStatus', 'trailer']) {
      form.set(key, UNKNOWN);
    }
    form.set('tag', known(['crime']));
    await stable();
  }
  /** Add by hand's Next, then (when the form went on, step 28.17) the Preview's Create. */
  const createByHand = async () => {
    button('app-entry-form button[type=submit]').click();
    await stable();
    if (page().step() === 'preview') {
      button('app-add-preview button.create').click();
      await stable();
    }
  };

  describe('Check and Preview (One entry)', () => {
    it('Check has the row; the chosen collections are the Preview’s summary and the create’s collectionIds', async () => {
      await open('.choice-one', TMDB_FIELDS);
      await toCheck();
      expect(row()?.querySelector('.row-label')?.textContent?.trim()).toBe('Collections');
      expect(row()?.querySelector('.chips')).toBeNull();
      expect(await offered('')).toEqual(['Marvel', 'Phase 1']);
      await choose('Phase 1', 'pha');
      await choose('Marvel');
      expect(chips()).toEqual(['Phase 1', 'Marvel']);
      // a chosen collection is not offered again
      expect(await offered('')).toEqual([]);
      expect(button('[data-row=collections] .chip[data-id=c1] .chip-remove').getAttribute('aria-label')).toBe(
        'Remove from Phase 1',
      );
      await toPreview();
      expect(el().querySelector('[data-summary=collections] dt')?.textContent?.trim()).toBe('Collections');
      expect(summary()).toBe('Phase 1, Marvel');
      vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
      button('app-add-preview button.create').click();
      const create = createRequest();
      expect(create.request.body).toMatchObject({ type: 'MOVIE', tmdbId: 949, collectionIds: ['c1', 'c0'] });
      create.flush(normalEntry('e1', 'Heat'));
      expect(ref.close).toHaveBeenCalledWith({ entryId: 'e1' });
    });

    it('none chosen: the summary reads None and the create has no collectionIds', async () => {
      await open('.choice-one', TMDB_FIELDS);
      await toCheck();
      await toPreview();
      expect(summary()).toBe('None');
      page().createChecked();
      const create = createRequest();
      expect(create.request.body).not.toHaveProperty('collectionIds');
      create.flush(normalEntry('e1', 'Heat'));
    });

    it('× on a chip leaves it out and puts the focus into the picker', async () => {
      await open('.choice-one', TMDB_FIELDS);
      await toCheck();
      await choose('Phase 1');
      await choose('Marvel');
      button('[data-row=collections] .chip[data-id=c1] .chip-remove').click();
      await stable();
      expect(chips()).toEqual(['Marvel']);
      expect(document.activeElement).toBe(el().querySelector('[data-row=collections] .picker-input'));
      await toPreview();
      expect(summary()).toBe('Marvel');
    });

    it('a refused collectionIds create names the collection in Preview and under the row in Check', async () => {
      await open('.choice-one', TMDB_FIELDS);
      await toCheck();
      await choose('Marvel');
      await choose('Phase 1');
      await toPreview();
      page().createChecked();
      createRequest().flush(
        { errors: { 'collectionIds[1]': 'is not a collection' } },
        { status: 400, statusText: 'Bad Request' },
      );
      await stable();
      expect(page().step()).toBe('preview');
      expect([...el().querySelectorAll('app-add-preview .form-error')].map((e) => e.textContent?.trim())).toEqual([
        'Phase 1 is not a collection.',
      ]);
      page().backToCheck();
      await stable();
      expect(rowError()).toBe('Phase 1 is not a collection.');
      // only on the row, not again as the form's general line
      const lines = [...el().querySelectorAll('app-tmdb-check .form-error')].map((e) => e.textContent?.trim());
      expect(lines).toEqual(['Phase 1 is not a collection.']);
    });

    it('the row is there without collections too: an empty picker, and None in the summary', async () => {
      await open('.choice-one', TMDB_FIELDS, []);
      await toCheck();
      expect(row()).not.toBeNull();
      expect(await offered('')).toEqual([]);
      await toPreview();
      expect(summary()).toBe('None');
    });

    it.runIf(FULL_BUILD)('full build: an entry made hidden is offered only hidden collections', async () => {
      await open('.choice-one', [...TMDB_FIELDS, HIDDEN_FIELD], [MARVEL, PHASE, SECRET]);
      await toCheck({ ...HEAT_PREVIEW, hidden: true } as TmdbValues);
      expect(await offered('')).toEqual(['Secret']);
      // switched back to normal: every collection fits
      button('app-tmdb-check .hide-toggle button').click();
      await stable();
      expect(await offered('')).toEqual(['Marvel', 'Phase 1', 'Secret']);
    });

    it.runIf(!FULL_BUILD)('the normal build offers every collection, even with full-mode data', async () => {
      await open('.choice-one', [...TMDB_FIELDS, HIDDEN_FIELD], [MARVEL, PHASE, SECRET]);
      await toCheck({ ...HEAT_PREVIEW, hidden: true } as TmdbValues);
      expect(await offered('')).toEqual(['Marvel', 'Phase 1', 'Secret']);
    });
  });

  describe('Add by hand', () => {
    it('the form has the row before Create; the chosen ones go into the create', async () => {
      await open('.choice-one', NORMAL_FIELDS);
      await byHand();
      const rows = [...el().querySelectorAll('app-entry-form .row')].map((r) => r.getAttribute('data-row'));
      expect(rows.at(-1)).toBe('collections');
      expect(row()?.nextElementSibling?.classList.contains('actions')).toBe(true);
      await choose('Phase 1');
      await createByHand();
      const create = createRequest();
      expect(create.request.body).toMatchObject({ type: 'MOVIE', title: 'Heat', collectionIds: ['c1'] });
      create.flush(normalEntry('e1', 'Heat'));
      expect(ref.close).toHaveBeenCalledWith({ entryId: 'e1' });
    });

    it('none chosen: no collectionIds', async () => {
      await open('.choice-one', NORMAL_FIELDS);
      await byHand();
      await createByHand();
      const create = createRequest();
      expect(create.request.body).not.toHaveProperty('collectionIds');
      create.flush(normalEntry('e1', 'Heat'));
    });

    it('a refused collectionIds create shows under the row, not as the general line', async () => {
      await open('.choice-one', NORMAL_FIELDS);
      await byHand();
      await choose('Phase 1');
      await createByHand();
      createRequest().flush(
        { errors: { 'collectionIds[0]': 'is not a collection', title: 'is too long' } },
        { status: 400, statusText: 'Bad Request' },
      );
      await stable();
      expect(page().step()).toBe('preview');
      expect(el().querySelector('app-add-preview')?.textContent).toContain('Phase 1 is not a collection.');
      button('app-add-preview button.back').click();
      await stable();
      expect(page().step()).toBe('manual');
      expect(rowError()).toBe('Phase 1 is not a collection.');
      expect(el().querySelector('app-entry-form .form-error.general')).toBeNull();
      expect(el().querySelector('[data-error-for=title]')?.textContent).toContain('is too long');
    });

    it.runIf(FULL_BUILD)('full build: a normal collection chosen before Hidden is switched on stops Create, with why', async () => {
      await open('.choice-one', FULL_FIELDS, [MARVEL, PHASE, SECRET]);
      await byHand();
      await choose('Marvel');
      await choose('Secret');
      button('app-entry-form .hide-toggle button').click();
      await stable();
      expect(await offered('')).toEqual([]);
      expect(el().querySelector('[data-row=collections] .chip[data-id=c0]')?.classList.contains('misfit')).toBe(true);
      expect(el().querySelector('[data-row=collections] .chip[data-id=h0]')?.classList.contains('misfit')).toBe(false);
      await createByHand();
      http.expectNone('/api/entries');
      expect(rowError()).toBe("Marvel is not hidden, so it can't hold a hidden entry.");
      // left out: the create goes through with the hidden one
      button('[data-row=collections] .chip[data-id=c0] .chip-remove').click();
      await stable();
      await createByHand();
      const create = createRequest();
      expect(create.request.body).toMatchObject({ hidden: true, collectionIds: ['h0'] });
      create.flush(fullEntry('e1', 'Heat', true));
    });
  });

  describe('Several entries', () => {
    it('each entry has its own row: chosen for one, empty again for the next', async () => {
      await open('.choice-several', NORMAL_FIELDS);
      await byHand('Thor');
      await choose('Phase 1');
      await createByHand();
      http.expectNone('/api/entries');
      await stable();
      expect(page().step()).toBe('title');
      await byHand('Loki');
      expect(chips()).toEqual([]);
      await createByHand();
      await stable();
      expect(ref.close).not.toHaveBeenCalled();
      // step 28.16: Done creates them, each with its own collections
      void page().done();
      const first = await vi.waitFor(() => createRequest());
      expect(first.request.body).toMatchObject({ title: 'Thor', collectionIds: ['c1'] });
      first.flush(normalEntry('e1', 'Thor'));
      const second = await vi.waitFor(() => createRequest());
      expect(second.request.body).not.toHaveProperty('collectionIds');
      second.flush(normalEntry('e2', 'Loki'));
      await vi.waitFor(() => expect(ref.close).toHaveBeenCalledWith({ changed: true }));
    });

    it('the Check step has the row too, and the Preview its summary', async () => {
      await open('.choice-several', TMDB_FIELDS);
      await toCheck();
      await choose('Marvel');
      await toPreview();
      expect(summary()).toBe('Marvel');
      // the runs only list the entry: the Preview's button reads Add (Create in One entry)
      expect(button('app-add-preview button.create').textContent?.trim()).toBe('Add');
      page().createChecked();
      http.expectNone('/api/entries');
      void page().done();
      const create = await vi.waitFor(() => createRequest());
      expect(create.request.body).toMatchObject({ collectionIds: ['c0'] });
      create.flush(normalEntry('e1', 'Heat'));
      await vi.waitFor(() => expect(ref.close).toHaveBeenCalled());
    });
  });

  describe('collection mode has no row', () => {
    it('a new collection’s Add a new entry: no row in Add by hand', async () => {
      data = { start: 'collection' };
      fixture = TestBed.createComponent(AddPage);
      fixture.detectChanges();
      http.expectOne('/api/fields').flush(NORMAL_FIELDS);
      http.expectOne('/api/collections').flush(LIST);
      await stable();
      const name = el().querySelector('.collection-step input[name="name"]') as HTMLInputElement;
      name.value = 'Phase 2';
      name.dispatchEvent(new Event('input'));
      await stable();
      button('.collection-step button.submit').click();
      await stable();
      expect(page().step()).toBe('fill');
      page().fillNewEntry();
      await byHand('Thor');
      expect(el().querySelector('app-entry-form')).not.toBeNull();
      expect(row()).toBeNull();
      await createByHand();
      http.expectNone('/api/entries');
      await stable();
      expect(page().step()).toBe('fill');
      void page().fillCreate();
      const create = await vi.waitFor(() => createRequest());
      expect(create.request.body).not.toHaveProperty('collectionIds');
      create.flush(normalEntry('e1', 'Thor'));
      (await vi.waitFor(() => http.expectOne((r) => r.method === 'POST' && r.url === '/api/collections'))).flush({
        ...PHASE,
        id: 'c9',
        name: 'Phase 2',
      });
    });

    it('an existing collection’s Add a new entry: no row in Check, no summary line; the create goes into it', async () => {
      data = { start: 'fill', collection: PHASE };
      fixture = TestBed.createComponent(AddPage);
      fixture.detectChanges();
      http.expectOne('/api/fields').flush(TMDB_FIELDS);
      http.expectOne('/api/collections').flush(LIST);
      http.expectOne('/api/collections/c1').flush({ collection: PHASE, parents: [], children: [], entryIds: [] });
      await stable();
      page().fillNewEntry();
      await stable();
      await toCheck();
      expect(el().querySelector('app-tmdb-check')).not.toBeNull();
      expect(row()).toBeNull();
      await toPreview();
      expect(el().querySelector('[data-summary=collections]')).toBeNull();
      page().createChecked();
      http.expectNone('/api/entries');
      void page().done();
      const create = await vi.waitFor(() => createRequest());
      expect(create.request.body.collectionIds).toEqual(['c1']);
      create.flush(normalEntry('e1', 'Heat'));
      await vi.waitFor(() => expect(ref.close).toHaveBeenCalledWith({ changed: true }));
    });
  });
});

describe('AddPage with a TMDB title picked outside the dialog (step 33)', () => {
  let fixture: ComponentFixture<AddPage>;
  let http: HttpTestingController;
  let data: AddDialogData = {};
  const ref = { close: vi.fn() };

  beforeEach(() => {
    data = {};
    ref.close.mockClear();
    TestBed.configureTestingModule({
      imports: [AddPage],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MatDialogRef, useValue: ref },
        { provide: MAT_DIALOG_DATA, useFactory: () => data },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => cleanUp(http));

  const el = () => fixture.nativeElement as HTMLElement;
  const page = () => fixture.componentInstance;
  const stable = async () => {
    fixture.detectChanges();
    await fixture.whenStable();
  };
  const HEAT: AddDialogData = { start: 'tmdb', tmdb: { tmdbId: 949, type: 'MOVIE', title: 'Heat' } };

  /** Opens the dialog for Heat: the fields and collections are read, then the title's data and the TMDB id check. */
  async function open(fields: FieldDef[] = TMDB_FIELDS, start: AddDialogData = HEAT) {
    data = start;
    fixture = TestBed.createComponent(AddPage);
    fixture.detectChanges();
    http.expectOne('/api/fields').flush(fields);
    http.expectOne('/api/collections').flush([]);
    await stable();
  }

  function answerPick(preview: TmdbValues = HEAT_PREVIEW, same: SimilarEntry[] = []) {
    http
      .expectOne((r) => r.url === '/api/entries/similar' && r.params.get('tmdbId') === '949' && r.params.get('type') === 'MOVIE')
      .flush(same);
    http
      .expectOne((r) => r.url === '/api/tmdb/preview' && r.params.get('tmdbId') === '949' && r.params.get('type') === 'MOVIE')
      .flush(preview);
  }

  it('goes straight to the Check step with the title, as a picked search result would: no title check, no search', async () => {
    await open();
    // while the data loads: the TMDB step with the loading bar (the pick's way)
    expect(page().step()).toBe('search');
    expect(el().querySelector('mat-progress-bar')).not.toBeNull();
    answerPick();
    await stable();
    expect(page().step()).toBe('check');
    expect(page().mode()).toBe('one');
    expect(page().title()).toBe('Heat');
    expect(page().type()).toBe('MOVIE');
    expect(el().querySelector('.mode-line')).toBeNull();
    expect(el().querySelector('[data-step=check][aria-current=step]')).not.toBeNull();
    http.expectNone((r) => r.url === '/api/tmdb/search');
    http.expectNone((r) => r.url === '/api/entries/similar' && r.params.has('title'));
  });

  it('shows the same-TMDB-id warning like for a picked result', async () => {
    await open();
    const same: SimilarEntry = { id: 'e9', type: 'MOVIE', title: 'Heat', year: 1995, status: 'WATCHED', watching: false, sameTmdbId: true };
    answerPick(HEAT_PREVIEW, [same]);
    await stable();
    expect(el().querySelector('.warning-region')?.textContent?.replace(/\s+/g, ' ')).toContain(
      'You already have this TMDB title: Heat (1995, Watched)',
    );
  });

  it('saves nothing until Create: Next goes to Preview, Create posts the entry and closes with it', async () => {
    await open();
    answerPick();
    await stable();
    http.expectNone('/api/entries');
    expect(fixture.debugElement.query((d) => d.componentInstance instanceof TmdbCheckComponent).componentInstance.submit()).toBe(true);
    await stable();
    expect(page().step()).toBe('preview');
    http.expectNone('/api/entries');
    page().createChecked();
    http.match('/api/ranking/status').forEach((r) => r.flush({ needsRounds: true, canRank: true, unranked: 2 }));
    const create = http.expectOne('/api/entries');
    expect(create.request.method).toBe('POST');
    expect(create.request.body).toMatchObject({ type: 'MOVIE', tmdbId: 949, title: 'Heat' });
    create.flush(normalEntry('e5', 'Heat'));
    await stable();
    expect(ref.close).toHaveBeenCalledWith(expect.objectContaining({ entryId: 'e5' }));
  });

  it.runIf(FULL_BUILD)('full mode pre-ticks "hidden" from the preview, as for a picked result', async () => {
    await open([...TMDB_FIELDS, HIDDEN_FIELD]);
    answerPick({ ...HEAT_PREVIEW, hidden: true } as TmdbValues);
    await stable();
    expect(el().querySelector('.hide-toggle button')?.getAttribute('aria-checked')).toBe('true');
  });

  it("a failed load shows the TMDB step's error note; Try again loads the title again", async () => {
    await open();
    http.expectOne((r) => r.url === '/api/entries/similar').flush([]);
    http
      .expectOne((r) => r.url === '/api/tmdb/preview')
      .flush({ errors: { tmdb: 'TMDB is not reachable right now' } }, { status: 503, statusText: 'Service Unavailable' });
    await stable();
    expect(page().step()).toBe('search');
    expect(el().querySelector('.tmdb-error')?.textContent).toContain('TMDB is not reachable right now');
    (el().querySelector('button.retry') as HTMLButtonElement).click();
    answerPick();
    await stable();
    expect(page().step()).toBe('check');
  });

  it("Back from Check searches TMDB for the title (the pick's way back)", async () => {
    await open();
    answerPick();
    await stable();
    page().backToResults();
    const search = http.expectOne((r) => r.url === '/api/tmdb/search');
    expect(search.request.params.get('query')).toBe('Heat');
    expect(search.request.params.get('type')).toBe('MOVIE');
    search.flush([HEAT_RESULT]);
    await stable();
    expect(el().querySelector('[data-tmdb-id="949"]')).not.toBeNull();
  });

  it('a series is looked up as a series', async () => {
    await open(TMDB_FIELDS, { start: 'tmdb', tmdb: { tmdbId: 1396, type: 'SERIES' } });
    expect(page().type()).toBe('SERIES');
    http.expectOne((r) => r.url === '/api/entries/similar' && r.params.get('type') === 'SERIES').flush([]);
    http
      .expectOne((r) => r.url === '/api/tmdb/preview' && r.params.get('tmdbId') === '1396' && r.params.get('type') === 'SERIES')
      .flush(BREAKING_BAD_PREVIEW);
    await stable();
    expect(page().step()).toBe('check');
  });
});
