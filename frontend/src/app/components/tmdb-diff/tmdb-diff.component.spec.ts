import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Entry, EntryRequest } from '../../models/entry.model';
import { TmdbDiff } from '../../models/tmdb.model';
import { normalEntry } from '../../testing/test-entries';
import { TEST_CAST_ATTACHED, TEST_KEYWORDS, TMDB_FIELDS } from '../../testing/test-tmdb';
import { TmdbDiffComponent } from './tmdb-diff.component';
import { COMPOSER, DIRECTOR, NETWORK, STUDIO, TRAILER } from '../../testing/test-fields';

describe('TmdbDiffComponent', () => {
  let fixture: ComponentFixture<TmdbDiffComponent>;
  let emitted: EntryRequest[];

  const entry: Entry = {
    ...normalEntry('e1', 'Heat (cut)'),
    runtimeMinutes: 160,
    fieldStates: { ...normalEntry('e1', 'x').fieldStates, title: 'KNOWN', runtimeMinutes: 'KNOWN', releaseDate: 'UNKNOWN' },
  };

  const diff: TmdbDiff = {
    entryId: 'e1',
    tmdbId: 949,
    differing: ['title', 'releaseDate', 'runtimeMinutes', 'seasons'],
    current: { type: 'MOVIE', tmdbId: 949, title: 'Heat (cut)', runtimeMinutes: 160, seasons: [{ seasonNumber: 1, episodeCount: 3 }] },
    tmdb: {
      type: 'MOVIE',
      tmdbId: 949,
      title: 'Heat',
      releaseDate: '1995-12-15',
      runtimeMinutes: 170,
      seasons: [
        { seasonNumber: 1, episodeCount: 3 },
        { seasonNumber: 2, episodeCount: 8 },
      ],
    },
  };

  async function render(d: TmdbDiff = diff) {
    fixture = TestBed.createComponent(TmdbDiffComponent);
    fixture.componentRef.setInput('fields', TMDB_FIELDS);
    fixture.componentRef.setInput('entry', entry);
    fixture.componentRef.setInput('diff', d);
    emitted = [];
    fixture.componentInstance.take.subscribe((r) => emitted.push(r));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const cmp = () => fixture.componentInstance;

  it('shows yours vs. TMDB for each differing field only, nothing ticked', async () => {
    await render();
    const rows = Array.from(el().querySelectorAll('tbody tr')).map((r) => r.getAttribute('data-row'));
    expect(rows).toEqual(['title', 'releaseDate', 'runtimeMinutes', 'seasons']);
    expect(el().querySelector('[data-row=title] .current')?.textContent).toContain('Heat (cut)');
    expect(el().querySelector('[data-row=title] .tmdb')?.textContent).toContain('Heat');
    expect(el().querySelector('[data-row=releaseDate] .current')?.textContent).toContain('–');
    expect(el().querySelector('[data-row=runtimeMinutes] .tmdb')?.textContent).toContain('2 h 50 min');
    expect(el().querySelector('[data-row=seasons] .current')?.textContent).toContain('1 season · 3 episodes');
    expect(el().querySelector('[data-row=seasons] .tmdb')?.textContent).toContain('2 seasons · 11 episodes');
    expect(el().querySelector('[data-row=description]')).toBeNull();
    expect(cmp().submit()).toBe(false);
    expect(emitted).toEqual([]);
  });

  it('takes over only the ticked values, seasons as a whole', async () => {
    await render();
    cmp().toggle('runtimeMinutes', true);
    cmp().toggle('releaseDate', true);
    cmp().toggle('seasons', true);
    cmp().toggle('releaseDate', false);
    expect(cmp().submit()).toBe(true);
    expect(emitted).toEqual([{ runtimeMinutes: 170, seasons: diff.tmdb.seasons }]);
  });

  it("takes TMDB's genres over by their TMDB id", async () => {
    await render({
      ...diff,
      differing: ['genre'],
      current: { type: 'MOVIE', tmdbId: 949, genres: [{ name: 'Crime' }] },
      tmdb: {
        type: 'MOVIE',
        tmdbId: 949,
        genres: [
          { tmdbGenreId: 80, name: 'Crime' },
          { tmdbGenreId: 28, name: 'Action' },
        ],
      },
    });
    cmp().toggle('genre', true);
    expect(cmp().submit()).toBe(true);
    expect(emitted).toEqual([{ tmdbGenreIds: [80, 28] }]);
  });

  it('says so when nothing differs', async () => {
    await render({ ...diff, differing: [], current: { type: 'MOVIE', tmdbId: 949 }, tmdb: { type: 'MOVIE', tmdbId: 949 } });
    expect(el().textContent).toContain('matches your entry');
    expect(el().querySelector('table')).toBeNull();
    expect(el().querySelector('[data-section=cast]')).toBeNull();
  });

  it('shows the cast also when nothing differs, attached roles ticked, and saves added and removed roles', async () => {
    await render({
      ...diff,
      differing: [],
      current: { type: 'MOVIE', tmdbId: 949 },
      tmdb: { type: 'MOVIE', tmdbId: 949 },
      cast: TEST_CAST_ATTACHED,
    });
    expect(el().textContent).toContain('matches your entry');
    expect(el().querySelector('[data-section=cast] [data-role="12446/0"] .attached')).not.toBeNull();
    expect(el().querySelector<HTMLInputElement>('[data-role="12446/0"] .attach input')?.checked).toBe(true);
    expect(cmp().submit()).toBe(false);
    const picker = fixture.debugElement.query((d) => d.name === 'app-cast-picker').componentInstance;
    const strangelove = { tmdbPersonId: 12446, tmdbCharacter: 'Dr. Strangelove', character: 'Dr. S', voice: false };
    picker.choiceChange.emit({ addCast: [strangelove], removeCast: ['r1'] });
    expect(cmp().submit()).toBe(true);
    expect(emitted).toEqual([{ addCast: [strangelove], removeCast: ['r1'] }]);
    // only unticking is a save too
    picker.choiceChange.emit({ addCast: [], removeCast: ['r2', 'r3'] });
    expect(cmp().submit()).toBe(true);
    expect(emitted[1]).toEqual({ removeCast: ['r2', 'r3'] });
  });

  describe('the keywords (step 34)', () => {
    const same = { ...diff, differing: [], current: { type: 'MOVIE' as const, tmdbId: 949 }, tmdb: { type: 'MOVIE' as const, tmdbId: 949 } };
    const names15 = TEST_KEYWORDS.slice(0, 15).map((k) => k.name);
    const keyword = (id: number) => el().querySelector<HTMLButtonElement>(`[data-section=keywords] [data-keyword="${id}"]`)!;
    const takeOver = () => el().querySelector<HTMLButtonElement>('button.take-over');

    it('shows them also when nothing differs, the first 15 ticked, and saves them as addTags', async () => {
      await render({ ...same, keywords: TEST_KEYWORDS });
      expect(el().textContent).toContain('matches your entry');
      const section = el().querySelector('[data-section=keywords]')!;
      expect(section.querySelector('h3')?.textContent).toBe('Keywords');
      expect(section.querySelectorAll('.keyword[aria-pressed="true"]').length).toBe(15);
      expect(takeOver()?.disabled).toBe(false);
      expect(cmp().submit()).toBe(true);
      expect(emitted).toEqual([{ addTags: names15 }]);
    });

    it('sends only what is left ticked, together with the ticked fields', async () => {
      await render({ ...diff, keywords: TEST_KEYWORDS });
      keyword(102).click(); // police away
      (el().querySelector('[data-section=keywords] .show-more') as HTMLButtonElement).click();
      fixture.detectChanges();
      keyword(117).click();
      cmp().toggle('title', true);
      fixture.detectChanges();
      expect(cmp().submit()).toBe(true);
      expect(emitted[0].title).toBe('Heat');
      expect(emitted[0].addTags).toEqual([...names15.filter((n) => n !== 'police'), 'k17']);
    });

    it('with every keyword clicked away nothing is chosen', async () => {
      const two = TEST_KEYWORDS.slice(0, 2);
      await render({ ...same, keywords: two });
      keyword(101).click();
      keyword(102).click();
      fixture.detectChanges();
      expect(takeOver()?.disabled).toBe(true);
      expect(cmp().submit()).toBe(false);
      expect(emitted).toEqual([]);
    });

    it('has no section without keywords', async () => {
      await render(same);
      expect(el().querySelector('[data-section=keywords]')).toBeNull();
      expect(takeOver()).toBeNull();
    });
  });
});

describe('TmdbDiffComponent: the composer (step 15)', () => {
  let fixture: ComponentFixture<TmdbDiffComponent>;
  let emitted: EntryRequest[];
  const entry: Entry = {
    ...normalEntry('e1', 'The Last of Us'),
    composer: 'Hans Zimmer',
    fieldStates: { ...normalEntry('e1', 'x').fieldStates, composer: 'KNOWN' },
  };
  const diff: TmdbDiff = {
    entryId: 'e1',
    tmdbId: 100088,
    differing: ['composer'],
    current: { type: 'SERIES', tmdbId: 100088, composers: [{ name: 'Hans Zimmer' }] },
    tmdb: {
      type: 'SERIES',
      tmdbId: 100088,
      composers: [
        { tmdbPersonId: 278, name: 'Gustavo Santaolalla' },
        { tmdbPersonId: 1639821, name: 'David Fleming' },
      ],
    },
  };

  async function render() {
    fixture = TestBed.createComponent(TmdbDiffComponent);
    fixture.componentRef.setInput('fields', [...TMDB_FIELDS, COMPOSER]);
    fixture.componentRef.setInput('entry', entry);
    fixture.componentRef.setInput('diff', diff);
    emitted = [];
    fixture.componentInstance.take.subscribe((r) => emitted.push(r));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const cmp = () => fixture.componentInstance;

  it("shows yours vs. TMDB's composers, nothing ticked, the chosen one taken over by TMDB person id", async () => {
    await render();
    expect(el().querySelector('[data-row=composer] .current')?.textContent).toContain('Hans Zimmer');
    const select = el().querySelector('[data-row=composer] select.composer-choice') as HTMLSelectElement;
    expect(select.options.length).toBe(2);
    expect(cmp().submit()).toBe(false);
    select.value = '1';
    select.dispatchEvent(new Event('change'));
    cmp().toggle('composer', true);
    expect(cmp().submit()).toBe(true);
    expect(emitted[0]).toEqual({ tmdbComposerId: 1639821 });
  });
});

describe('TmdbDiffComponent: directors and creators (step 20)', () => {
  let fixture: ComponentFixture<TmdbDiffComponent>;
  let emitted: EntryRequest[];
  const entry = (directors: string[]): Entry => ({
    ...normalEntry('e1', 'The Matrix'),
    ...(directors.length ? { directors } : {}),
    fieldStates: { ...normalEntry('e1', 'x').fieldStates, director: directors.length ? 'KNOWN' : 'MISSING' },
  });
  const diff = (current: { tmdbPersonId?: number; name: string }[]): TmdbDiff => ({
    entryId: 'e1',
    tmdbId: 603,
    differing: ['director'],
    current: { type: 'MOVIE', tmdbId: 603, directors: current },
    tmdb: {
      type: 'MOVIE',
      tmdbId: 603,
      directors: [
        { tmdbPersonId: 9339, name: 'Lana Wachowski' },
        { tmdbPersonId: 9340, name: 'Lilly Wachowski' },
        { tmdbPersonId: 1091, name: 'Third Person' },
      ],
    },
  });

  async function render(e: Entry, d: TmdbDiff) {
    fixture = TestBed.createComponent(TmdbDiffComponent);
    fixture.componentRef.setInput('fields', [...TMDB_FIELDS, DIRECTOR]);
    fixture.componentRef.setInput('entry', e);
    fixture.componentRef.setInput('diff', d);
    emitted = [];
    fixture.componentInstance.take.subscribe((r) => emitted.push(r));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const cmp = () => fixture.componentInstance;
  const boxes = () => [...el().querySelectorAll<HTMLInputElement>('[data-row=director] .candidate input')];

  it('an empty list: all candidates, the first two ticked; taking it over sends their TMDB person ids', async () => {
    await render(entry([]), diff([]));
    expect(el().querySelector('[data-row=director] .current')?.textContent?.trim()).toBe('–');
    expect(boxes().map((b) => b.checked)).toEqual([true, true, false]);
    expect(cmp().submit()).toBe(false);
    cmp().toggle('director', true);
    expect(cmp().submit()).toBe(true);
    expect(emitted[0]).toEqual({ tmdbDirectorIds: [9339, 9340] });
  });

  it('the ones the entry already has start ticked (by TMDB id, else by name); ticking changes the list', async () => {
    await render(entry(['lilly wachowski', 'Someone Else']), diff([{ name: 'lilly wachowski' }, { name: 'Someone Else' }]));
    expect(el().querySelector('[data-row=director] .current')?.textContent).toContain('lilly wachowski, Someone Else');
    expect(boxes().map((b) => b.checked)).toEqual([false, true, false]);
    boxes()[2].click();
    fixture.detectChanges();
    cmp().toggle('director', true);
    cmp().submit();
    expect(emitted[0]).toEqual({ tmdbDirectorIds: [9340, 1091] });

    await render(entry(['Lana']), diff([{ tmdbPersonId: 9339, name: 'Lana' }]));
    expect(boxes().map((b) => b.checked)).toEqual([true, false, false]);
  });

  it('nothing ticked takes nothing over', async () => {
    await render(entry([]), diff([]));
    boxes()[0].click();
    boxes()[1].click();
    fixture.detectChanges();
    cmp().toggle('director', true);
    expect(cmp().submit()).toBe(false);
  });
});

describe('TmdbDiffComponent: studios and networks (step 21)', () => {
  let fixture: ComponentFixture<TmdbDiffComponent>;
  let emitted: EntryRequest[];
  const entry = (studios: string[]): Entry => ({
    ...normalEntry('e1', 'Breaking Bad'),
    type: 'SERIES',
    studios: studios.map((name, i) => ({ id: `s${i}`, name })),
    fieldStates: { ...normalEntry('e1', 'x').fieldStates, studio: studios.length ? 'KNOWN' : 'MISSING', network: 'MISSING' },
  });
  const diff = (current: { tmdbId?: number; name: string }[]): TmdbDiff => ({
    entryId: 'e1',
    tmdbId: 1396,
    differing: ['studio', 'network'],
    current: { type: 'SERIES', tmdbId: 1396, studios: current, networks: [] },
    tmdb: {
      type: 'SERIES',
      tmdbId: 1396,
      studios: [
        { tmdbId: 11073, name: 'Sony Pictures Television' },
        { tmdbId: 33742, name: 'High Bridge Productions' },
        { tmdbId: 2605, name: 'Gran Via Productions' },
      ],
      networks: [{ tmdbId: 174, name: 'AMC' }],
    },
  });

  async function render(e: Entry, d: TmdbDiff) {
    fixture = TestBed.createComponent(TmdbDiffComponent);
    fixture.componentRef.setInput('fields', [...TMDB_FIELDS, STUDIO, NETWORK]);
    fixture.componentRef.setInput('entry', e);
    fixture.componentRef.setInput('diff', d);
    emitted = [];
    fixture.componentInstance.take.subscribe((r) => emitted.push(r));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const cmp = () => fixture.componentInstance;
  const boxes = (key: string) => [...el().querySelectorAll<HTMLInputElement>(`[data-row=${key}] .candidate input`)];

  it('an empty list: all candidates, only the first ticked, nothing taken by default; taking sends the TMDB ids', async () => {
    await render(entry([]), diff([]));
    expect(el().querySelector('[data-row=studio] .current')?.textContent?.trim()).toBe('–');
    expect(boxes('studio').map((b) => b.checked)).toEqual([true, false, false]);
    expect(boxes('network').map((b) => b.checked)).toEqual([true]);
    expect(cmp().submit()).toBe(false);
    cmp().toggle('studio', true);
    cmp().toggle('network', true);
    expect(cmp().submit()).toBe(true);
    expect(emitted[0]).toEqual({ tmdbStudioIds: [11073], tmdbNetworkIds: [174] });
  });

  it('the ones the entry already has start ticked (by TMDB id, else by name); ticking changes the list', async () => {
    await render(entry(['gran via productions', 'Mine']), diff([{ name: 'gran via productions' }, { name: 'Mine' }]));
    expect(el().querySelector('[data-row=studio] .current')?.textContent).toContain('gran via productions, Mine');
    expect(boxes('studio').map((b) => b.checked)).toEqual([false, false, true]);
    boxes('studio')[1].click();
    fixture.detectChanges();
    cmp().toggle('studio', true);
    cmp().submit();
    expect(emitted[0]).toEqual({ tmdbStudioIds: [33742, 2605] });

    await render(entry(['Sony']), diff([{ tmdbId: 33742, name: 'Sony' }]));
    expect(boxes('studio').map((b) => b.checked)).toEqual([false, true, false]);
  });

  it('nothing ticked takes nothing over', async () => {
    await render(entry([]), diff([]));
    boxes('studio')[0].click();
    fixture.detectChanges();
    cmp().toggle('studio', true);
    expect(cmp().submit()).toBe(false);
  });
});

describe('TmdbDiffComponent: the trailer (step 16)', () => {
  let fixture: ComponentFixture<TmdbDiffComponent>;
  let emitted: EntryRequest[];
  let played: string[];
  const entry: Entry = {
    ...normalEntry('e1', 'Heat'),
    trailer: 'dQw4w9WgXcQ',
    fieldStates: { ...normalEntry('e1', 'x').fieldStates, trailer: 'KNOWN' },
  };
  const diff: TmdbDiff = {
    entryId: 'e1',
    tmdbId: 949,
    differing: ['trailer'],
    current: { type: 'MOVIE', tmdbId: 949, trailer: 'dQw4w9WgXcQ' },
    tmdb: { type: 'MOVIE', tmdbId: 949, trailer: '14oNcFxiVaQ' },
  };

  async function render(e: Entry = entry, d: TmdbDiff = diff) {
    fixture = TestBed.createComponent(TmdbDiffComponent);
    fixture.componentRef.setInput('fields', [...TMDB_FIELDS, TRAILER]);
    fixture.componentRef.setInput('entry', e);
    fixture.componentRef.setInput('diff', d);
    emitted = [];
    played = [];
    fixture.componentInstance.take.subscribe((r) => emitted.push(r));
    fixture.componentInstance.trailerPreview.subscribe((k) => played.push(k));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const cmp = () => fixture.componentInstance;

  it("shows both links with a Preview each, nothing ticked, TMDB's taken over by its key", async () => {
    await render();
    expect(el().querySelector('[data-row=trailer] .current')?.textContent).toContain('watch?v=dQw4w9WgXcQ');
    expect(el().querySelector('[data-row=trailer] .tmdb')?.textContent).toContain('watch?v=14oNcFxiVaQ');
    (el().querySelector('[data-row=trailer] button.tmdb-trailer') as HTMLButtonElement).click();
    (el().querySelector('[data-row=trailer] button.current-trailer') as HTMLButtonElement).click();
    expect(played).toEqual(['14oNcFxiVaQ', 'dQw4w9WgXcQ']);
    expect(cmp().submit()).toBe(false);
    cmp().toggle('trailer', true);
    expect(cmp().submit()).toBe(true);
    expect(emitted[0]).toEqual({ trailer: '14oNcFxiVaQ' });
  });

  it("step 29: an entry's Dailymotion trailer shows as its Dailymotion link next to TMDB's YouTube one", async () => {
    const dm: Entry = { ...entry, trailer: 'dailymotion:x8abc12' };
    await render(dm, { ...diff, current: { type: 'MOVIE', tmdbId: 949, trailer: 'dailymotion:x8abc12' } });
    expect(el().querySelector('[data-row=trailer] .current')?.textContent).toContain(
      'https://www.dailymotion.com/video/x8abc12',
    );
    expect(el().querySelector('[data-row=trailer] .tmdb')?.textContent).toContain('watch?v=14oNcFxiVaQ');
    (el().querySelector('[data-row=trailer] button.tmdb-trailer') as HTMLButtonElement).click();
    (el().querySelector('[data-row=trailer] button.current-trailer') as HTMLButtonElement).click();
    expect(played).toEqual(['14oNcFxiVaQ', 'dailymotion:x8abc12']);
    expect(cmp().submit()).toBe(false);
  });

  it('an entry without a trailer has only the Preview of TMDB', async () => {
    const none: Entry = { ...normalEntry('e1', 'Heat'), fieldStates: { ...normalEntry('e1', 'x').fieldStates, trailer: 'MISSING' } };
    await render(none, { ...diff, current: { type: 'MOVIE', tmdbId: 949 } });
    expect(el().querySelector('[data-row=trailer] button.current-trailer')).toBeNull();
    expect(el().querySelector('[data-row=trailer] button.tmdb-trailer')).not.toBeNull();
  });
});
