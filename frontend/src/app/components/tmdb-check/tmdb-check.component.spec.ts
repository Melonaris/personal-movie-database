import { ComponentFixture, TestBed } from '@angular/core/testing';
import { EntryRequest } from '../../models/entry.model';
import { FieldDef } from '../../models/field.model';
import { TmdbValues } from '../../models/tmdb.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { HIDDEN_FIELD } from '../../testing/test-entries';
import { COMPOSER, RATING, TRAILER } from '../../testing/test-fields';
import { BREAKING_BAD_PREVIEW, HEAT_PREVIEW, TEST_CAST, TMDB_FIELDS } from '../../testing/test-tmdb';
import { known, UNKNOWN } from '../../utils/field-values';
import { TmdbCheckComponent } from './tmdb-check.component';

/** Renders the Check step and collects what it emits. */
function setup() {
  const ctx = {
    fixture: undefined as unknown as ComponentFixture<TmdbCheckComponent>,
    emitted: [] as EntryRequest[],
    played: [] as string[],
  };
  const api = {
    async render(tmdb: TmdbValues, fields: FieldDef[] = TMDB_FIELDS) {
      ctx.fixture = TestBed.createComponent(TmdbCheckComponent);
      ctx.fixture.componentRef.setInput('fields', fields);
      ctx.fixture.componentRef.setInput('tmdb', tmdb);
      ctx.emitted = [];
      ctx.played = [];
      ctx.fixture.componentInstance.saved.subscribe((r) => ctx.emitted.push(r));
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

  it('the status is Watchlist · Watched (Watching not yet), Watchlist by default', async () => {
    await t.render(HEAT_PREVIEW);
    const options = [...rowEl('status').querySelectorAll('[role=radio]')];
    expect(options.map((o) => o.textContent?.trim())).toEqual(['Watchlist', 'Watched']);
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

  it('the rating (U8) starts as Unknown and is sent as UNKNOWN when left empty', async () => {
    await t.render(HEAT_PREVIEW, [...TMDB_FIELDS, RATING]);
    expect(toggle('rating')).toBeNull();
    expect(tick('rating')!.checked).toBe(true);
    expect(control('rating').disabled).toBe(false);
    expect(control('rating').placeholder).toBe('Unknown');
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.emitted[0]).not.toHaveProperty('rating');
    expect(t.ctx.emitted[0].unknownFields).toEqual(['rating']);
    control('rating').value = '8';
    control('rating').dispatchEvent(new Event('input'));
    await stable();
    expect(tick('rating')!.checked).toBe(false);
    expect(cmp().submit()).toBe(true);
    expect(t.ctx.emitted[1].rating).toBe(8);
    control('rating').value = '';
    control('rating').dispatchEvent(new Event('input'));
    await stable();
    expect(tick('rating')!.checked).toBe(true);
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
    expect(cmp().card().composer).toBe('Elliot Goldenthal');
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
