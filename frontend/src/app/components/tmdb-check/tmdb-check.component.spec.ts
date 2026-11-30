import { ComponentFixture, TestBed } from '@angular/core/testing';
import { EntryRequest } from '../../models/entry.model';
import { FieldDef } from '../../models/field.model';
import { TmdbValues } from '../../models/tmdb.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { HIDDEN_FIELD } from '../../testing/test-entries';
import { COMPOSER, COPIES, CREATOR, DIRECTOR, NETWORK, STUDIO, TRAILER } from '../../testing/test-fields';
import { BREAKING_BAD_PREVIEW, HEAT_PREVIEW, TEST_CAST, TEST_KEYWORDS, TMDB_FIELDS } from '../../testing/test-tmdb';
import { known, UNKNOWN } from '../../utils/field-values';
import { CheckResult, TmdbCheckComponent } from './tmdb-check.component';

/** Renders the Check step and collects what it emits. */
function setup() {
  const ctx = {
    fixture: undefined as unknown as ComponentFixture<TmdbCheckComponent>,
    emitted: [] as EntryRequest[],
    results: [] as CheckResult[],
    played: [] as string[],
  };
  const api = {
    async render(tmdb: TmdbValues, fields: FieldDef[] = TMDB_FIELDS) {
      ctx.fixture = TestBed.createComponent(TmdbCheckComponent);
      ctx.fixture.componentRef.setInput('fields', fields);
      ctx.fixture.componentRef.setInput('tmdb', tmdb);
      ctx.emitted = [];
      ctx.results = [];
      ctx.played = [];
      ctx.fixture.componentInstance.checked.subscribe((r) => {
        ctx.results.push(r);
        ctx.emitted.push(r.request);
      });
      ctx.fixture.componentInstance.trailerPreview.subscribe((k) => ctx.played.push(k));
      ctx.fixture.detectChanges();
      await ctx.fixture.whenStable();
    },
    el: () => ctx.fixture.nativeElement as HTMLElement,
    cmp: () => ctx.fixture.componentInstance,
    row: (key: string) => ctx.fixture.componentInstance.rows().find((r) => r.field.key === key)!,
    rowEl: (key: string) => (ctx.fixture.nativeElement as HTMLElement).querySelector(`[data-row="${key}"]`) as HTMLElement,
    /** The row's own input (not the Unknown tick). */
    control: (key: string) =>
      api.rowEl(key).querySelector('input:not([type=checkbox]), textarea, select') as HTMLInputElement,
    toggle: (key: string) => api.rowEl(key).querySelector('[role=switch]') as HTMLButtonElement | null,
    tick: (key: string) => api.rowEl(key).querySelector('.unknown-toggle input') as HTMLInputElement | null,
    async stable() {
      ctx.fixture.detectChanges();
      await ctx.fixture.whenStable();
    },
    ctx,
  };
  return api;
}

describe('TmdbCheckComponent', () => {
  const t = setup();
  const { el, cmp, row, rowEl, control, toggle, tick, stable } = t;

  it('shows one row per field of the type: label, value and the switch where TMDB has a value', async () => {
    await t.render(HEAT_PREVIEW);
    expect(rowEl('runtimeMinutes')).not.toBeNull();
    expect(rowEl('seriesStatus')).toBeNull();
    expect(rowEl('title').querySelector('.row-label')?.textContent?.trim()).toBe('Title');
    expect(control('title').value).toBe('Heat');
    expect(control('runtimeMinutes').value).toBe('2 h 50 min');
    expect(toggle('title')?.getAttribute('aria-label')).toBe('Take Title from TMDB');
    expect(toggle('title')?.getAttribute('aria-checked')).toBe('true');
    expect(row('title').applied).toBe(true);
    // TMDB never provides tags or the status: no switch, the slot stays (empty)
    expect(rowEl('tag').querySelector('.row-switch')).not.toBeNull();
    expect(toggle('tag')).toBeNull();
    expect(toggle('status')).toBeNull();
    expect(el().querySelector('mat-checkbox.apply, mat-form-field, mat-slide-toggle')).toBeNull();
    expect(el().textContent).not.toMatch(/Not on TMDB|Your choice/);
  });

  it('a taken value is flat and read-only; the release date in full', async () => {
    await t.render(HEAT_PREVIEW);
    expect(control('title').readOnly).toBe(true);
    expect(control('title').classList).toContain('flat');
    expect(control('releaseDate').value).toBe('15 December 1995');
    expect(tick('releaseDate')?.closest('.unknown-toggle')?.classList).toContain('reserved');
  });

  it('switching off keeps the same input and the slots, no node added or removed', async () => {
    await t.render(HEAT_PREVIEW);
    const cell = rowEl('description');
    const before = [...cell.querySelectorAll('*')];
    const input = control('description');
    toggle('description')!.click();
    await stable();
    expect(toggle('description')!.getAttribute('aria-checked')).toBe('false');
    expect(control('description')).toBe(input);
    expect([...cell.querySelectorAll('*')]).toEqual(before);
    expect(input.readOnly).toBe(false);
    expect(input.classList).not.toContain('flat');
    expect(tick('description')?.closest('.unknown-toggle')?.classList).not.toContain('reserved');
    toggle('description')!.click();
    await stable();
    expect([...cell.querySelectorAll('*')]).toEqual(before);
  });

  it("off, the input starts empty with TMDB's value as the placeholder, and nothing is sent from it", async () => {
    await t.render(HEAT_PREVIEW);
    toggle('posterPath')!.click();
    toggle('originalTitle')!.click();
    await stable();
    expect(control('posterPath').value).toBe('');
    expect(control('posterPath').placeholder).toBe('/heat.jpg');
    expect(control('originalTitle').placeholder).toBe('Heat');
    expect(cmp().submit()).toBe(false);
    await stable();
    // the original title needs input: its placeholder is no value
    expect(el().querySelector('[data-error-for=originalTitle]')?.textContent).toContain(
      'needs a value or must be marked unknown',
    );
    expect(el().querySelector('[data-error-for=posterPath]')).toBeNull();
    tick('originalTitle')!.click();
    await stable();
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.emitted[0]).not.toHaveProperty('posterPath');
    expect(t.ctx.emitted[0]).not.toHaveProperty('originalTitle');
    expect(t.ctx.emitted[0].unknownFields).toEqual(['originalTitle']);
  });

  it('off, a typed value is sent; a date starts from TMDB\'s (no placeholder there)', async () => {
    await t.render(HEAT_PREVIEW);
    toggle('runtimeMinutes')!.click();
    toggle('releaseDate')!.click();
    await stable();
    expect(control('runtimeMinutes').type).toBe('number');
    expect(control('runtimeMinutes').placeholder).toBe('170');
    expect(control('releaseDate').type).toBe('date');
    expect(control('releaseDate').value).toBe('1995-12-15');
    control('runtimeMinutes').value = '175';
    control('runtimeMinutes').dispatchEvent(new Event('input'));
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.emitted[0].runtimeMinutes).toBe(175);
    expect(t.ctx.emitted[0].releaseDate).toBe('1995-12-15');
  });

  it('the Unknown tick clears and disables the input, which shows "Unknown"', async () => {
    await t.render(HEAT_PREVIEW);
    toggle('description')!.click();
    await stable();
    control('description').value = 'Mine';
    control('description').dispatchEvent(new Event('input'));
    await stable();
    tick('description')!.click();
    await stable();
    expect(control('description').disabled).toBe(true);
    expect(control('description').value).toBe('');
    expect(control('description').placeholder).toBe('Unknown');
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.emitted[0]).not.toHaveProperty('description');
    expect(t.ctx.emitted[0].unknownFields).toEqual(['description']);
  });

  it('the description is a text area four lines high with the switch on and off', async () => {
    await t.render(HEAT_PREVIEW);
    expect(control('description').tagName).toBe('TEXTAREA');
    expect(control('description').getAttribute('rows')).toBe('4');
    toggle('description')!.click();
    await stable();
    expect(control('description').getAttribute('rows')).toBe('4');
  });

  it("a movie's status is Watchlist · Watched (no Watching in the DOM, U7), Watchlist by default", async () => {
    await t.render(HEAT_PREVIEW);
    const options = [...rowEl('status').querySelectorAll('[role=radio]')];
    expect(options.map((o) => o.textContent?.trim())).toEqual(['Watchlist', 'Watched']);
    expect(rowEl('status').textContent).not.toContain('Watching');
    expect(rowEl('status').querySelector('app-start-progress')).toBeNull();
    expect(rowEl('status').querySelector('[role=radiogroup]')?.getAttribute('aria-label')).toBe('Status');
    expect(options[0].getAttribute('aria-checked')).toBe('true');
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.emitted[0].status).toBe('WANT_TO_WATCH');
    (options[1] as HTMLButtonElement).click();
    await stable();
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.emitted[1].status).toBe('WATCHED');
  });

  it('emits a create request with the taken TMDB values and the status', async () => {
    await t.render(HEAT_PREVIEW);
    cmp().setStatus('WATCHED');
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.emitted).toEqual([
      {
        type: 'MOVIE',
        title: 'Heat',
        originalTitle: 'Heat',
        description: 'A crime saga.',
        releaseDate: '1995-12-15',
        runtimeMinutes: 170,
        posterPath: '/heat.jpg',
        tmdbId: 949,
        tmdbGenreIds: [28, 80],
        status: 'WATCHED',
        lastWatchedOn: '2000-01-01',
      },
    ]);
    expect(t.ctx.emitted[0]).not.toHaveProperty('hidden');
  });

  it('the poster row: the thumbnail and its path while on, a path input off', async () => {
    await t.render(HEAT_PREVIEW);
    expect(rowEl('posterPath').querySelector('img.poster')?.getAttribute('src')).toBe(
      'https://image.tmdb.org/t/p/w92/heat.jpg',
    );
    expect(control('posterPath').value).toBe('/heat.jpg');
    toggle('posterPath')!.click();
    await stable();
    expect(rowEl('posterPath').querySelector('img.poster')).toBeNull();
    expect(rowEl('posterPath').querySelector('.thumb-slot')).not.toBeNull();
  });

  it('a field TMDB does not provide needs a value or unknown', async () => {
    await t.render({ type: 'MOVIE', tmdbId: 1, title: 'Short' });
    expect(cmp().submit()).toBe(false);
    expect(Object.keys(cmp()['localErrors']())).toEqual(
      expect.arrayContaining(['originalTitle', 'description', 'releaseDate', 'runtimeMinutes']),
    );
    for (const key of ['originalTitle', 'description', 'releaseDate', 'runtimeMinutes']) {
      cmp().setOwn(key, UNKNOWN);
    }
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.emitted[0].unknownFields).toEqual(['originalTitle', 'description', 'releaseDate', 'runtimeMinutes']);
  });

  it("Next emits the Preview card with the Check step's current values", async () => {
    await t.render({ ...HEAT_PREVIEW, trailer: '14oNcFxiVaQ' }, [...TMDB_FIELDS, TRAILER]);
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.results[0].card).toEqual({
      type: 'MOVIE',
      title: 'Heat',
      year: 1995,
      pill: 'watchlist',
      releaseDate: '15 December 1995',
      runtime: '2 h 50 min',
      seasons: undefined,
      trailer: '14oNcFxiVaQ',
      castCount: 0,
      genres: ['Action', 'Crime'],
      studios: [],
      networks: undefined,
      posterPath: '/heat.jpg',
    });
    expect(t.ctx.results[0].start).toBeNull();
    // changed in Check: the next card follows
    toggle('title')!.click();
    toggle('trailer')!.click();
    await stable();
    cmp().setOwn('title', known('Heat (1995)'));
    cmp().setStatus('WATCHED');
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.results[1].card).toMatchObject({ title: 'Heat (1995)', pill: 'watched', trailer: undefined });
  });

  it('a series takes its seasons and airing status from TMDB, and the seasons can be left out', async () => {
    await t.render(BREAKING_BAD_PREVIEW);
    expect(rowEl('runtimeMinutes')).toBeNull();
    expect(el().querySelector('[data-tmdb-value=seasons]')?.textContent).toContain('2 seasons · 20 episodes');
    expect(control('seriesStatus').tagName).toBe('SELECT');
    expect(control('seriesStatus').disabled).toBe(true);
    cmp().submit();
    expect(t.ctx.emitted[0].seriesStatus).toBe('ENDED');
    expect(t.ctx.emitted[0].seasons).toEqual(BREAKING_BAD_PREVIEW.seasons);
    toggle('seasons')!.click();
    await stable();
    expect(el().querySelector('[data-tmdb-value=seasons]')?.textContent).toContain('None');
    cmp().submit();
    expect(t.ctx.emitted[1]).not.toHaveProperty('seasons');
  });

  describe('genres', () => {
    const chips = () => [...rowEl('genre').querySelectorAll('.chip')].map((c) => c.getAttribute('data-name'));

    it("have no switch and start with TMDB's genres as chips", async () => {
      await t.render(HEAT_PREVIEW);
      expect(toggle('genre')).toBeNull();
      expect(chips()).toEqual(['Action', 'Crime']);
    });

    it("send TMDB's by TMDB id and own ones by name", async () => {
      await t.render(HEAT_PREVIEW);
      cmp().setOwn('genre', known(['Crime', 'Heist']));
      expect(cmp().submit()).toBe(true);
      expect(t.ctx.emitted[0].genres).toEqual(['Heist']);
      expect(t.ctx.emitted[0].tmdbGenreIds).toEqual([80]);
    });

    it("suggest the session's genres plus TMDB's not chosen yet, without duplicates ignoring case", async () => {
      await t.render(HEAT_PREVIEW);
      cmp().setOwn('genre', known(['Crime']));
      t.ctx.fixture.componentRef.setInput('genreSuggestions', [{ id: 'g1', name: 'action' }]);
      cmp()['searchLabels'](row('genre').field, 'ac');
      await stable();
      expect(cmp()['genreOffer']().map((l) => l.name)).toEqual(['action']);
      t.ctx.fixture.componentRef.setInput('genreSuggestions', [{ id: 'g2', name: 'Drama' }]);
      cmp()['searchLabels'](row('genre').field, 'a');
      await stable();
      // Action matches "a" and is not chosen; Crime is chosen (the chips leave it out)
      expect(cmp()['genreOffer']().map((l) => l.name)).toEqual(['Drama', 'Action']);
      const input = rowEl('genre').querySelector('input.chip-input') as HTMLInputElement;
      input.value = 'a';
      input.dispatchEvent(new Event('input'));
      await stable();
      expect([...rowEl('genre').querySelectorAll('[role=option]')].map((o) => o.textContent?.trim())).toEqual([
        'Drama',
        'Action',
      ]);
      input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      await stable();
      expect(rowEl('genre').querySelector('[role=listbox]')).toBeNull();
    });
  });

  it('normal mode has no hide toggle', async () => {
    await t.render(HEAT_PREVIEW);
    expect(el().querySelector('.hide-toggle')).toBeNull();
    expect(el().textContent).not.toMatch(/hidden/i);
    cmp().submit();
    expect(t.ctx.emitted[0]).not.toHaveProperty('hidden');
  });

  it.runIf(FULL_BUILD)('full mode has the toggle in Check and always sends hidden', async () => {
    await t.render({ ...HEAT_PREVIEW, hidden: false } as TmdbValues, [...TMDB_FIELDS, HIDDEN_FIELD]);
    expect(el().querySelector('.hide-toggle')).not.toBeNull();
    cmp().submit();
    expect(t.ctx.emitted[0]).toMatchObject({ hidden: false });
  });

  it.runIf(!FULL_BUILD)('the normal build has no toggle even for a full-mode preview', async () => {
    await t.render({ ...HEAT_PREVIEW, hidden: true } as TmdbValues, [...TMDB_FIELDS, HIDDEN_FIELD]);
    expect(el().querySelector('.hide-toggle')).toBeNull();
  });

  it.runIf(FULL_BUILD)('full mode: a pre-ticked toggle sends hidden, can be unticked, and a new title starts at its default again', async () => {
    const flagged = { ...HEAT_PREVIEW, hidden: true } as TmdbValues;
    await t.render(flagged, [...TMDB_FIELDS, HIDDEN_FIELD]);
    const hideToggle = () => el().querySelector('.hide-toggle button') as HTMLButtonElement;
    expect(hideToggle().getAttribute('aria-checked')).toBe('true');
    cmp().submit();
    expect(t.ctx.emitted[0]).toMatchObject({ hidden: true });

    hideToggle().click();
    await stable();
    expect(hideToggle().getAttribute('aria-checked')).toBe('false');
    cmp().submit();
    expect(t.ctx.emitted[1]).toMatchObject({ hidden: false });

    // another title with the same default: ticked again
    t.ctx.fixture.componentRef.setInput('tmdb', { ...flagged, tmdbId: 950 });
    await stable();
    expect(hideToggle().getAttribute('aria-checked')).toBe('true');
  });

  it('a new title starts over: every switch on, Watchlist, own values gone', async () => {
    await t.render(HEAT_PREVIEW);
    toggle('title')!.click();
    cmp().setStatus('WATCHED');
    await stable();
    t.ctx.fixture.componentRef.setInput('tmdb', { ...HEAT_PREVIEW, tmdbId: 950 });
    await stable();
    expect(toggle('title')!.getAttribute('aria-checked')).toBe('true');
    expect(cmp().status()).toBe('WANT_TO_WATCH');
  });

  describe('the cast', () => {
    it('sits below its label over the full width in two columns with photos, nothing ticked; ticked roles go as addCast', async () => {
      await t.render({ ...HEAT_PREVIEW, cast: TEST_CAST });
      const section = rowEl('cast');
      expect(section.firstElementChild?.textContent?.trim()).toBe('Cast');
      expect(section.querySelector('.cast-picker')?.classList).toContain('columns');
      expect(cmp().submit()).toBe(true);
      expect(t.ctx.emitted[0].addCast).toBeUndefined();

      const picker = t.ctx.fixture.debugElement.query((d) => d.name === 'app-cast-picker').componentInstance;
      expect(picker.photos()).toBe(true);
      const wirt = { tmdbPersonId: 7, tmdbCharacter: 'Wirt', character: 'Wirt', voice: true };
      picker.choiceChange.emit({ addCast: [wirt], removeCast: [] });
      expect(cmp().submit()).toBe(true);
      expect(t.ctx.emitted[1].addCast).toEqual([wirt]);
      expect(t.ctx.emitted[1].removeCast).toBeUndefined();

      // a new title starts over
      t.ctx.fixture.componentRef.setInput('tmdb', { ...HEAT_PREVIEW, cast: TEST_CAST });
      await stable();
      expect(cmp().submit()).toBe(true);
      expect(t.ctx.emitted[2].addCast).toBeUndefined();
    });

    it('has no cast section without a cast', async () => {
      await t.render(HEAT_PREVIEW);
      expect(rowEl('cast')).toBeNull();
    });
  });

  describe('the keywords (step 34)', () => {
    const keyword = (id: number) => rowEl('keywords').querySelector<HTMLButtonElement>(`[data-keyword="${id}"]`)!;
    const names15 = TEST_KEYWORDS.slice(0, 15).map((k) => k.name);

    it('offers the first 15 ticked and sends them as addTags with the create', async () => {
      await t.render({ ...HEAT_PREVIEW, keywords: TEST_KEYWORDS });
      const line = rowEl('keywords');
      expect(line.querySelector('.row-label')?.textContent?.trim()).toBe('Keywords');
      expect(line.querySelectorAll('.keyword[aria-pressed="true"]').length).toBe(15);
      expect(line.querySelector('.keywords-hint')?.textContent).toContain('added as tags');
      expect(cmp().submit()).toBe(true);
      expect(t.ctx.emitted[0].addTags).toEqual(names15);
      expect(t.ctx.emitted[0].tags).toBeUndefined();
    });

    it('leaves out the ones clicked away and adds the ones ticked after Show more, in TMDB order', async () => {
      await t.render({ ...HEAT_PREVIEW, keywords: TEST_KEYWORDS });
      keyword(101).click(); // heist away
      (rowEl('keywords').querySelector('.show-more') as HTMLButtonElement).click();
      await stable();
      expect(keyword(118).getAttribute('aria-pressed')).toBe('false');
      keyword(118).click();
      keyword(116).click();
      await stable();
      expect(cmp().submit()).toBe(true);
      expect(t.ctx.emitted[0].addTags).toEqual([...names15.slice(1), 'k16', 'k18']);
    });

    it('sends no addTags when every keyword is clicked away, and starts over for a new title', async () => {
      const few = TEST_KEYWORDS.slice(0, 2);
      await t.render({ ...HEAT_PREVIEW, keywords: few });
      keyword(101).click();
      keyword(102).click();
      await stable();
      expect(cmp().submit()).toBe(true);
      expect(t.ctx.emitted[0].addTags).toBeUndefined();
      t.ctx.fixture.componentRef.setInput('tmdb', { ...HEAT_PREVIEW, keywords: few });
      await stable();
      expect(cmp().submit()).toBe(true);
      expect(t.ctx.emitted[1].addTags).toEqual(['heist', 'police']);
    });

    it('has no keywords row without keywords', async () => {
      await t.render(HEAT_PREVIEW);
      expect(rowEl('keywords')).toBeNull();
      expect(cmp().submit()).toBe(true);
      expect(t.ctx.emitted[0].addTags).toBeUndefined();
    });
  });
});

describe('TmdbCheckComponent: the composer (step 15)', () => {
  const t = setup();
  const { el, cmp, row, control, toggle, stable } = t;
  const two = {
    ...BREAKING_BAD_PREVIEW,
    composers: [
      { tmdbPersonId: 278, name: 'Gustavo Santaolalla' },
      { tmdbPersonId: 1639821, name: 'David Fleming' },
    ],
  };
  const render = (tmdb: TmdbValues) => t.render(tmdb, [...TMDB_FIELDS, COMPOSER]);

  it("takes TMDB's composer by default and sends it by TMDB person id", async () => {
    await render({ ...HEAT_PREVIEW, composers: [{ tmdbPersonId: 5581, name: 'Elliot Goldenthal' }] });
    expect(row('composer').applied).toBe(true);
    expect(control('composer').value).toBe('Elliot Goldenthal');
    expect(control('composer').readOnly).toBe(true);
    expect(el().querySelector('select.composer-choice')).toBeNull();
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.emitted[0].tmdbComposerId).toBe(5581);
    expect(t.ctx.emitted[0].composer).toBeUndefined();
  });

  it('offers a choice when TMDB lists several composers', async () => {
    await render(two);
    const select = el().querySelector('select.composer-choice') as HTMLSelectElement;
    expect([...select.options].map((o) => o.textContent?.trim())).toEqual(['Gustavo Santaolalla', 'David Fleming']);
    select.value = '1';
    select.dispatchEvent(new Event('change'));
    await stable();
    expect(row('composer').tmdb).toEqual(known('David Fleming'));
    cmp().submit();
    expect(t.ctx.emitted[0].tmdbComposerId).toBe(1639821);
  });

  it("off, the composer is typed by hand (TMDB's as the placeholder) and sent by name", async () => {
    await render(two);
    toggle('composer')!.click();
    await stable();
    expect(control('composer').placeholder).toBe('Gustavo Santaolalla');
    expect(control('composer').value).toBe('');
    cmp().setOwn('composer', known('Someone Else'));
    cmp().submit();
    expect(t.ctx.emitted[0].composer).toBe('Someone Else');
    expect(t.ctx.emitted[0].tmdbComposerId).toBeUndefined();
  });

  it('without a TMDB composer the row is an empty input, no switch, and nothing is sent', async () => {
    await render(HEAT_PREVIEW);
    expect(row('composer').tmdb).toBeUndefined();
    expect(toggle('composer')).toBeNull();
    cmp().submit();
    expect(t.ctx.emitted[0].composer).toBeUndefined();
    expect(t.ctx.emitted[0].tmdbComposerId).toBeUndefined();
  });
});

describe('TmdbCheckComponent: directors and creators (step 20)', () => {
  const t = setup();
  const { el, cmp, row, rowEl, toggle, stable } = t;
  const render = (tmdb: TmdbValues) => t.render(tmdb, [...TMDB_FIELDS, DIRECTOR, CREATOR]);
  const three = {
    ...HEAT_PREVIEW,
    directors: [
      { tmdbPersonId: 9339, name: 'Lana Wachowski' },
      { tmdbPersonId: 9340, name: 'Lilly Wachowski' },
      { tmdbPersonId: 1091, name: 'Third Person' },
    ],
  };
  const boxes = (key: string) => [...rowEl(key).querySelectorAll<HTMLInputElement>('.candidate input[type=checkbox]')];
  const names = (key: string) => [...rowEl(key).querySelectorAll('.candidate')].map((c) => c.textContent?.trim());

  it('three candidates: all listed, the first two ticked and sent by TMDB person id', async () => {
    await render(three);
    expect(rowEl('creator')).toBeNull();
    expect(row('director').applied).toBe(true);
    expect(toggle('director')?.getAttribute('aria-label')).toBe('Take Director from TMDB');
    expect(names('director')).toEqual(['Lana Wachowski', 'Lilly Wachowski', 'Third Person']);
    expect(boxes('director').map((b) => b.checked)).toEqual([true, true, false]);
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.emitted[0].tmdbDirectorIds).toEqual([9339, 9340]);
    expect(t.ctx.emitted[0].directors).toBeUndefined();
  });

  it('ticking and unticking change what is sent, in TMDB order; none ticked sends nothing', async () => {
    await render(three);
    boxes('director')[2].click();
    boxes('director')[0].click();
    await stable();
    cmp().submit();
    expect(t.ctx.emitted[0].tmdbDirectorIds).toEqual([9340, 1091]);
    boxes('director')[1].click();
    boxes('director')[2].click();
    await stable();
    expect(cmp().effective()['director']).toEqual({ state: 'MISSING' });
    cmp().submit();
    expect(t.ctx.emitted[1].tmdbDirectorIds).toBeUndefined();
    expect(t.ctx.emitted[1].directors).toBeUndefined();
  });

  it('one candidate is ticked', async () => {
    await render({ ...HEAT_PREVIEW, directors: [{ tmdbPersonId: 638, name: 'Michael Mann' }] });
    expect(boxes('director').map((b) => b.checked)).toEqual([true]);
    cmp().submit();
    expect(t.ctx.emitted[0].tmdbDirectorIds).toEqual([638]);
  });

  it('no candidate: the row is empty movable chips, no switch, and nothing is sent', async () => {
    await render({ ...HEAT_PREVIEW, directors: [] });
    expect(toggle('director')).toBeNull();
    expect(row('director').applied).toBe(false);
    expect(boxes('director')).toEqual([]);
    expect(rowEl('director').querySelector('app-label-chips')).not.toBeNull();
    expect(rowEl('director').querySelector('.chip')).toBeNull();
    cmp().submit();
    expect(t.ctx.emitted[0].directors).toBeUndefined();
    expect(t.ctx.emitted[0].tmdbDirectorIds).toBeUndefined();
  });

  it("switched off, the row is one's own names (sent as names), with filmmaker suggestions", async () => {
    await render(three);
    const searches: string[] = [];
    cmp().labelSearch.subscribe((s) => searches.push(s.kind));
    toggle('director')!.click();
    await stable();
    expect(boxes('director')).toEqual([]);
    // review 20.10 finding 8: TMDB's names as the placeholder, like the other rows
    expect((rowEl('director').querySelector('.chip-input') as HTMLInputElement).placeholder).toBe(
      'Lana Wachowski, Lilly Wachowski, Third Person',
    );
    cmp().setOwn('director', known(['Someone', 'Else']));
    await stable();
    expect(rowEl('director').querySelectorAll('.chip').length).toBe(2);
    expect(rowEl('director').querySelector('.chip-earlier')).not.toBeNull();
    const input = rowEl('director').querySelector('.chip-input') as HTMLInputElement;
    input.value = 'So';
    input.dispatchEvent(new Event('input'));
    await new Promise((r) => setTimeout(r, 200));
    expect(searches).toContain('filmmaker');
    cmp().submit();
    expect(t.ctx.emitted[0].directors).toEqual(['Someone', 'Else']);
    expect(t.ctx.emitted[0].tmdbDirectorIds).toBeUndefined();
    expect(el().textContent).not.toContain('Third Person');
  });

  it("a series' creators work the same way", async () => {
    await render({
      ...BREAKING_BAD_PREVIEW,
      creators: [
        { tmdbPersonId: 1295692, name: 'Neil Druckmann' },
        { tmdbPersonId: 35796, name: 'Craig Mazin' },
      ],
    });
    expect(rowEl('director')).toBeNull();
    expect(boxes('creator').map((b) => b.checked)).toEqual([true, true]);
    cmp().submit();
    expect(t.ctx.emitted[0].tmdbCreatorIds).toEqual([1295692, 35796]);
  });
});

describe('TmdbCheckComponent: studios and networks (step 21)', () => {
  const t = setup();
  const { cmp, row, rowEl, toggle, stable } = t;
  const render = (tmdb: TmdbValues) => t.render(tmdb, [...TMDB_FIELDS, STUDIO, NETWORK]);
  const three = {
    ...HEAT_PREVIEW,
    studios: [
      { tmdbId: 174, name: 'Warner Bros. Pictures' },
      { tmdbId: 508, name: 'Regency Enterprises' },
      { tmdbId: 675, name: 'Forward Pass' },
    ],
  };
  const boxes = (key: string) => [...rowEl(key).querySelectorAll<HTMLInputElement>('.candidate input[type=checkbox]')];
  const names = (key: string) => [...rowEl(key).querySelectorAll('.candidate')].map((c) => c.textContent?.trim());

  it('three candidates: all listed in TMDB order, only the first ticked and sent by TMDB id', async () => {
    await render(three);
    expect(rowEl('network')).toBeNull();
    expect(row('studio').applied).toBe(true);
    expect(toggle('studio')?.getAttribute('aria-label')).toBe('Take Studio from TMDB');
    expect(names('studio')).toEqual(['Warner Bros. Pictures', 'Regency Enterprises', 'Forward Pass']);
    expect(boxes('studio').map((b) => b.checked)).toEqual([true, false, false]);
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.emitted[0].tmdbStudioIds).toEqual([174]);
    expect(t.ctx.emitted[0].studios).toBeUndefined();
    expect(t.ctx.results[0].card.studios).toEqual(['Warner Bros. Pictures']);
  });

  it('others can be ticked as well or instead, sent in TMDB order; none ticked leaves the field empty', async () => {
    await render(three);
    boxes('studio')[2].click();
    boxes('studio')[1].click();
    await stable();
    cmp().submit();
    expect(t.ctx.emitted[0].tmdbStudioIds).toEqual([174, 508, 675]);
    boxes('studio')[0].click();
    boxes('studio')[1].click();
    await stable();
    cmp().submit();
    expect(t.ctx.emitted[1].tmdbStudioIds).toEqual([675]);
    boxes('studio')[2].click();
    await stable();
    expect(cmp().effective()['studio']).toEqual({ state: 'MISSING' });
    cmp().submit();
    expect(t.ctx.emitted[2].tmdbStudioIds).toBeUndefined();
    expect(t.ctx.emitted[2].studios).toBeUndefined();
  });

  it('no candidate: the empty chips input, no switch, nothing sent', async () => {
    await render({ ...HEAT_PREVIEW, studios: [] });
    expect(toggle('studio')).toBeNull();
    expect(boxes('studio')).toEqual([]);
    expect(rowEl('studio').querySelector('app-label-chips')).not.toBeNull();
    expect(rowEl('studio').querySelector('.chip')).toBeNull();
    cmp().submit();
    expect(t.ctx.emitted[0].studios).toBeUndefined();
    expect(t.ctx.emitted[0].tmdbStudioIds).toBeUndefined();
  });

  it("switched off, the row is one's own names (sent as names), with studio suggestions", async () => {
    await render(three);
    const searches: string[] = [];
    cmp().labelSearch.subscribe((s) => searches.push(s.kind));
    toggle('studio')!.click();
    await stable();
    expect(boxes('studio')).toEqual([]);
    expect((rowEl('studio').querySelector('.chip-input') as HTMLInputElement).placeholder).toBe(
      'Warner Bros. Pictures, Regency Enterprises, Forward Pass',
    );
    cmp().setOwn('studio', known(['A24']));
    const input = rowEl('studio').querySelector('.chip-input') as HTMLInputElement;
    input.value = 'A';
    input.dispatchEvent(new Event('input'));
    await new Promise((r) => setTimeout(r, 200));
    expect(searches).toContain('studio');
    cmp().submit();
    expect(t.ctx.emitted[0].studios).toEqual(['A24']);
    expect(t.ctx.emitted[0].tmdbStudioIds).toBeUndefined();
  });

  it("a series' networks work the same way, and the card names both", async () => {
    await render({
      ...BREAKING_BAD_PREVIEW,
      studios: [{ tmdbId: 11073, name: 'Sony Pictures Television' }],
      networks: [
        { tmdbId: 174, name: 'AMC' },
        { tmdbId: 49, name: 'HBO' },
      ],
    });
    expect(boxes('network').map((b) => b.checked)).toEqual([true, false]);
    cmp().submit();
    expect(t.ctx.emitted[0].tmdbNetworkIds).toEqual([174]);
    expect(t.ctx.emitted[0].tmdbStudioIds).toEqual([11073]);
    expect(t.ctx.results[0].card).toMatchObject({ studios: ['Sony Pictures Television'], networks: ['AMC'] });
  });
});

describe('TmdbCheckComponent: the trailer (step 16)', () => {
  const t = setup();
  const { cmp, row, rowEl, control, toggle, tick, stable } = t;
  const render = (tmdb: TmdbValues) => t.render(tmdb, [...TMDB_FIELDS, TRAILER]);

  it("is prefilled with TMDB's link and the switch, and Preview plays it", async () => {
    await render({ ...HEAT_PREVIEW, trailer: '14oNcFxiVaQ' });
    expect(row('trailer').applied).toBe(true);
    expect(toggle('trailer')?.getAttribute('aria-checked')).toBe('true');
    expect(control('trailer').value).toBe('https://www.youtube.com/watch?v=14oNcFxiVaQ');
    expect(control('trailer').readOnly).toBe(true);
    (rowEl('trailer').querySelector('button.preview') as HTMLButtonElement).click();
    expect(t.ctx.played).toEqual(['14oNcFxiVaQ']);
    cmp().submit();
    expect(t.ctx.emitted[0].trailer).toBe('14oNcFxiVaQ');
  });

  it('off, a typed link is previewed and sent as its key, or Unknown', async () => {
    await render({ ...HEAT_PREVIEW, trailer: '14oNcFxiVaQ' });
    toggle('trailer')!.click();
    await stable();
    expect(control('trailer').value).toBe('');
    expect(control('trailer').placeholder).toBe('https://www.youtube.com/watch?v=14oNcFxiVaQ');
    control('trailer').value = 'https://youtu.be/dQw4w9WgXcQ';
    control('trailer').dispatchEvent(new Event('input'));
    await stable();
    (rowEl('trailer').querySelector('button.preview') as HTMLButtonElement).click();
    expect(t.ctx.played).toEqual(['dQw4w9WgXcQ']);
    cmp().submit();
    expect(t.ctx.emitted[0].trailer).toBe('dQw4w9WgXcQ');
    tick('trailer')!.click();
    await stable();
    cmp().submit();
    expect(t.ctx.emitted[1]).not.toHaveProperty('trailer');
    expect(t.ctx.emitted[1].unknownFields).toEqual(['trailer']);
  });

  it('step 29: off, a Dailymotion link is previewed and sent as its stored key', async () => {
    await render({ ...HEAT_PREVIEW, trailer: '14oNcFxiVaQ' });
    toggle('trailer')!.click();
    await stable();
    control('trailer').value = 'https://www.dailymotion.com/video/x8abc12';
    control('trailer').dispatchEvent(new Event('input'));
    await stable();
    (rowEl('trailer').querySelector('button.preview') as HTMLButtonElement).click();
    expect(t.ctx.played).toEqual(['dailymotion:x8abc12']);
    cmp().submit();
    expect(t.ctx.emitted[0].trailer).toBe('dailymotion:x8abc12');
  });


  it('off, a bare video key goes through Next: the browser does not validate the form (review R81)', async () => {
    await render({ ...HEAT_PREVIEW, trailer: '14oNcFxiVaQ' });
    expect((t.el().querySelector('form') as HTMLFormElement).noValidate).toBe(true);
    toggle('trailer')!.click();
    await stable();
    control('trailer').value = 'dQw4w9WgXcQ';
    control('trailer').dispatchEvent(new Event('input'));
    await stable();
    (t.el().querySelector('button.next') as HTMLButtonElement).click();
    expect(t.ctx.emitted.length).toBe(1);
    expect(t.ctx.emitted[0].trailer).toBe('dQw4w9WgXcQ');
  });

  it('without a TMDB trailer: an empty input with just the Unknown tick, no switch, nothing sent', async () => {
    await render(HEAT_PREVIEW);
    expect(row('trailer').tmdb).toBeUndefined();
    expect(toggle('trailer')).toBeNull();
    expect(control('trailer').value).toBe('');
    expect(tick('trailer')).not.toBeNull();
    expect((rowEl('trailer').querySelector('button.preview') as HTMLButtonElement).disabled).toBe(true);
    cmp().submit();
    expect(t.ctx.emitted[0].trailer).toBeUndefined();
  });
});

describe('TmdbCheckComponent: Watching for a series (U7)', () => {
  const t = setup();
  const { cmp, rowEl, stable } = t;
  const radios = () => [...rowEl('status').querySelectorAll('[role=radio]')] as HTMLButtonElement[];
  const radio = (text: string) => radios().find((r) => r.textContent?.trim() === text)!;
  const inputs = () => [...rowEl('status').querySelectorAll('app-start-progress input')] as HTMLInputElement[];
  async function type(input: HTMLInputElement, value: string) {
    input.value = value;
    input.dispatchEvent(new Event('input'));
    await stable();
  }

  it('offers Watchlist · Watching · Watched for a series; Watching shows Season and Episode, 1 and 1', async () => {
    await t.render(BREAKING_BAD_PREVIEW);
    expect(radios().map((r) => r.textContent?.trim())).toEqual(['Watchlist', 'Watching', 'Watched']);
    expect(inputs()).toEqual([]);
    radio('Watching').click();
    await stable();
    expect(cmp().status()).toBe('WATCHING');
    expect(inputs().map((i) => [i.name, i.value])).toEqual([
      ['currentSeason', '1'],
      ['currentEpisode', '1'],
    ]);
    expect([...rowEl('status').querySelectorAll('app-start-progress label')].map((l) => l.textContent?.trim())).toEqual([
      'Season',
      'Episode',
    ]);
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.emitted[0].status).toBe('WANT_TO_WATCH');
    expect(t.ctx.results[0].start).toEqual({ currentSeason: 1, currentEpisode: 1 });
    expect(t.ctx.results[0].card.pill).toBe('watching');
    expect(t.ctx.results[0].card.seasons).toBe('2 seasons · 20 episodes');
  });

  it('an overwritten season and episode are sent as typed', async () => {
    await t.render(BREAKING_BAD_PREVIEW);
    cmp().setStatus('WATCHING');
    await stable();
    await type(inputs()[0], '2');
    await type(inputs()[1], '5');
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.results[0].start).toEqual({ currentSeason: 2, currentEpisode: 5 });
  });

  it('a season or episode beyond the known seasons is refused under the row', async () => {
    await t.render(BREAKING_BAD_PREVIEW);
    cmp().setStatus('WATCHING');
    await stable();
    await type(inputs()[0], '3');
    expect(cmp().submit()).toBe(false);
    await stable();
    const error = () => rowEl('status').querySelector('[data-error-for=status]');
    expect(error()?.textContent?.trim()).toBe("Season 3 doesn't exist.");
    expect(inputs()[0].getAttribute('aria-invalid')).toBe('true');
    await type(inputs()[0], '1');
    expect(error()).toBeNull();
    await type(inputs()[1], '8');
    expect(cmp().submit()).toBe(false);
    await stable();
    expect(error()?.textContent?.trim()).toBe('Season 1 has only 7 episodes.');
    await type(inputs()[1], '0');
    expect(cmp().submit()).toBe(false);
    await stable();
    expect(error()?.textContent?.trim()).toBe('Season must be 0 or more and episode 1 or more.');
    expect(t.ctx.emitted).toEqual([]);
    // without TMDB's seasons taken nothing is known about them: only the numbers (season 0 or more, episode 1 or more)
    (rowEl('seasons').querySelector('[role=switch]') as HTMLButtonElement).click();
    await type(inputs()[0], '9');
    await type(inputs()[1], '30');
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.results[0].start).toEqual({ currentSeason: 9, currentEpisode: 30 });
  });

  it("a number of 11 or an episode 0 gets the form's own message under the row through Next (review R81)", async () => {
    await t.render(BREAKING_BAD_PREVIEW, [...TMDB_FIELDS, COPIES]);
    const next = () => (t.el().querySelector('button.next') as HTMLButtonElement).click();
    const copies = rowEl('copies').querySelector('input:not([type=checkbox])') as HTMLInputElement;
    await type(copies, '11');
    next();
    await stable();
    expect(rowEl('copies').querySelector('[data-error-for=copies]')?.textContent).toContain('at most 10');
    await type(copies, '8');
    cmp().setStatus('WATCHING');
    await stable();
    await type(inputs()[1], '0');
    next();
    await stable();
    expect(rowEl('status').querySelector('[data-error-for=status]')?.textContent?.trim()).toBe(
      'Season must be 0 or more and episode 1 or more.',
    );
    expect(t.ctx.emitted).toEqual([]);
  });

  it('a refused Next moves the focus to the first row with an error (review R86)', async () => {
    await t.render(BREAKING_BAD_PREVIEW, [...TMDB_FIELDS, COPIES]);
    const next = t.el().querySelector('button.next') as HTMLButtonElement;
    const copies = rowEl('copies').querySelector('input:not([type=checkbox])') as HTMLInputElement;
    await type(copies, '11');
    next.focus();
    next.click();
    await stable();
    expect(document.activeElement).toBe(copies);
    await type(copies, '8');
    cmp().setStatus('WATCHING');
    await stable();
    await type(inputs()[1], '0');
    next.focus();
    next.click();
    await stable();
    // the status row: its first invalid input (Season, both are marked)
    expect(document.activeElement).toBe(inputs()[0]);
  });

  it('the inputs are absent without Watching', async () => {
    await t.render(BREAKING_BAD_PREVIEW);
    cmp().setStatus('WATCHING');
    await stable();
    expect(inputs().length).toBe(2);
    radio('Watched').click();
    await stable();
    expect(inputs()).toEqual([]);
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.emitted[0].status).toBe('WATCHED');
    expect(t.ctx.results[0].start).toBeNull();
  });

  it('falls back to Watchlist when Watching disappears while picked (a movie)', async () => {
    await t.render(BREAKING_BAD_PREVIEW);
    cmp().setStatus('WATCHING');
    await stable();
    t.ctx.fixture.componentRef.setInput('tmdb', HEAT_PREVIEW);
    await stable();
    expect(cmp().status()).toBe('WANT_TO_WATCH');
    expect(rowEl('status').querySelector('app-start-progress')).toBeNull();
  });
});

describe('TmdbCheckComponent: Watched asks for the Last watched date', () => {
  const t = setup();
  const { cmp, rowEl, stable } = t;
  const radio = (text: string) =>
    ([...rowEl('status').querySelectorAll('[role=radio]')] as HTMLButtonElement[]).find(
      (r) => r.textContent?.trim() === text,
    )!;
  const date = () => rowEl('status').querySelector('app-last-watched input') as HTMLInputElement | null;
  async function type(value: string) {
    date()!.value = value;
    date()!.dispatchEvent(new Event('input'));
    await stable();
  }

  it('shows a Last watched date only with Watched, 1 January 2000 by default, and sends it (a movie)', async () => {
    await t.render(HEAT_PREVIEW);
    expect(date()).toBeNull();
    radio('Watched').click();
    await stable();
    expect(date()?.type).toBe('date');
    expect(date()?.name).toBe('lastWatchedOn');
    expect(date()?.value).toBe('2000-01-01');
    expect(rowEl('status').querySelector('app-last-watched label')?.textContent?.trim()).toBe('Last watched');
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.emitted[0].status).toBe('WATCHED');
    expect(t.ctx.emitted[0].lastWatchedOn).toBe('2000-01-01');
    expect(t.ctx.results[0].start).toBeNull();
    expect(t.ctx.results[0].card.lastWatched).toBe('1 January 2000');

    radio('Watchlist').click();
    await stable();
    expect(date()).toBeNull();
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.emitted[1].lastWatchedOn).toBeUndefined();
    expect(t.ctx.results[1].card.lastWatched).toBeUndefined();
  });

  it('sends a typed date; for a series too, and never with Watching', async () => {
    await t.render(BREAKING_BAD_PREVIEW);
    radio('Watched').click();
    await stable();
    await type('2024-03-01');
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.emitted[0].lastWatchedOn).toBe('2024-03-01');
    expect(t.ctx.results[0].start).toBeNull();
    radio('Watching').click();
    await stable();
    expect(date()).toBeNull();
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.emitted[1].lastWatchedOn).toBeUndefined();
  });

  it('an empty date is refused under the row until one is entered', async () => {
    await t.render(HEAT_PREVIEW);
    cmp().setStatus('WATCHED');
    await stable();
    await type('');
    expect(cmp().submit()).toBe(false);
    await stable();
    const error = () => rowEl('status').querySelector('[data-error-for=status]');
    expect(error()?.textContent?.trim()).toBe('Enter the day you last watched it.');
    expect(date()?.getAttribute('aria-invalid')).toBe('true');
    expect(t.ctx.emitted).toEqual([]);
    await type('2010-05-05');
    expect(error()).toBeNull();
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.emitted[0].lastWatchedOn).toBe('2010-05-05');
  });

  it('a new TMDB title starts over at Watchlist and 1 January 2000', async () => {
    await t.render(HEAT_PREVIEW);
    cmp().setStatus('WATCHED');
    await stable();
    await type('2024-03-01');
    t.ctx.fixture.componentRef.setInput('tmdb', BREAKING_BAD_PREVIEW);
    await stable();
    expect(cmp().status()).toBe('WANT_TO_WATCH');
    cmp().setStatus('WATCHED');
    await stable();
    expect(date()?.value).toBe('2000-01-01');
  });
});
