import { ComponentFixture, TestBed } from '@angular/core/testing';
import { EntryRequest } from '../../models/entry.model';
import { FieldDef } from '../../models/field.model';
import { TmdbValues } from '../../models/tmdb.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { HIDDEN_FIELD } from '../../testing/test-entries';
import { BREAKING_BAD_PREVIEW, HEAT_PREVIEW, TEST_CAST, TMDB_FIELDS } from '../../testing/test-tmdb';
import { known, UNKNOWN } from '../../utils/field-values';
import { TmdbPreviewComponent } from './tmdb-preview.component';
import { COMPOSER, TRAILER } from '../../testing/test-fields';

describe('TmdbPreviewComponent', () => {
  let fixture: ComponentFixture<TmdbPreviewComponent>;
  let emitted: EntryRequest[];

  async function render(tmdb: TmdbValues, fields: FieldDef[] = TMDB_FIELDS) {
    fixture = TestBed.createComponent(TmdbPreviewComponent);
    fixture.componentRef.setInput('fields', fields);
    fixture.componentRef.setInput('tmdb', tmdb);
    emitted = [];
    fixture.componentInstance.saved.subscribe((r) => emitted.push(r));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const cmp = () => fixture.componentInstance;
  const row = (key: string) => cmp().rows().find((r) => r.field.key === key)!;

  it('shows one row per field of the type, TMDB values applied by default', async () => {
    await render(HEAT_PREVIEW);
    expect(el().querySelector('[data-row=runtimeMinutes]')).not.toBeNull();
    expect(el().querySelector('[data-row=seriesStatus]')).toBeNull();
    expect(el().querySelector('[data-tmdb-value=title]')?.textContent).toContain('Heat');
    expect(el().querySelector('[data-tmdb-value=runtimeMinutes]')?.textContent).toContain('2 h 50 min');
    expect(el().querySelector('[data-tmdb-value=genre]')?.textContent).toContain('Action, Crime');
    expect(row('title').applied).toBe(true);
    // TMDB never provides the status: always an input
    expect(row('status').tmdb).toBeUndefined();
    expect(el().querySelector('[data-row=status] app-value-or-unknown')).not.toBeNull();
  });

  it('requires the status (and anything else TMDB lacks) before saving', async () => {
    await render(HEAT_PREVIEW);
    expect(cmp().submit()).toBe(false);
    await fixture.whenStable();
    expect(el().querySelector('[data-error-for=status]')?.textContent).toContain('needs a value or must be marked unknown');
    expect(emitted).toEqual([]);
  });

  it('emits a create request with the applied TMDB values and the chosen status', async () => {
    await render(HEAT_PREVIEW);
    cmp().setOwn('status', known('WATCHED'));
    expect(cmp().submit()).toBe(true);
    expect(emitted).toEqual([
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
    expect(emitted[0]).not.toHaveProperty('hidden');
  });

  it("sends TMDB's genres by TMDB id and own genres by name", async () => {
    await render(HEAT_PREVIEW);
    cmp().setApplied(row('genre'), false);
    cmp().setOwn('genre', known(['Crime', 'Heist']));
    cmp().setOwn('status', known('WATCHED'));
    expect(cmp().submit()).toBe(true);
    expect(emitted[0].genres).toEqual(['Heist']);
    expect(emitted[0].tmdbGenreIds).toEqual([80]);
  });

  it('unticking a row overwrites it with an own value, or marks it unknown', async () => {
    await render(HEAT_PREVIEW);
    cmp().setApplied(row('runtimeMinutes'), false);
    await fixture.whenStable();
    expect(el().querySelector('[data-row=runtimeMinutes] app-value-or-unknown')).not.toBeNull();
    // starts from TMDB's value
    expect(cmp().effective()['runtimeMinutes']).toEqual(known(170));
    cmp().setOwn('runtimeMinutes', known(175));
    cmp().setApplied(row('description'), false);
    cmp().setOwn('description', UNKNOWN);
    cmp().setOwn('status', known('WANT_TO_WATCH'));
    cmp().submit();
    expect(emitted[0].runtimeMinutes).toBe(175);
    expect(emitted[0]).not.toHaveProperty('description');
    expect(emitted[0].unknownFields).toEqual(['description']);
  });

  it('a field TMDB does not provide needs a value or unknown', async () => {
    await render({ type: 'MOVIE', tmdbId: 1, title: 'Short' });
    cmp().setOwn('status', known('WATCHED'));
    expect(cmp().submit()).toBe(false);
    expect(Object.keys(cmp()['localErrors']())).toEqual(
      expect.arrayContaining(['originalTitle', 'description', 'releaseDate', 'runtimeMinutes']),
    );
    for (const key of ['originalTitle', 'description', 'releaseDate', 'runtimeMinutes']) {
      cmp().setOwn(key, UNKNOWN);
    }
    expect(cmp().submit()).toBe(true);
    expect(emitted[0].unknownFields).toEqual(['originalTitle', 'description', 'releaseDate', 'runtimeMinutes']);
  });

  it('a series takes its seasons and airing status from TMDB, and the seasons can be left out', async () => {
    await render(BREAKING_BAD_PREVIEW);
    expect(el().querySelector('[data-row=runtimeMinutes]')).toBeNull();
    expect(el().querySelector('[data-tmdb-value=seasons]')?.textContent).toContain('2 seasons · 20 episodes');
    cmp().setOwn('status', known('WANT_TO_WATCH'));
    cmp().submit();
    expect(emitted[0].seriesStatus).toBe('ENDED');
    expect(emitted[0].seasons).toEqual(BREAKING_BAD_PREVIEW.seasons);
    cmp()['applySeasons'].set(false);
    cmp().submit();
    expect(emitted[1]).not.toHaveProperty('seasons');
  });

  it('the live card shows the finished entry', async () => {
    await render(HEAT_PREVIEW);
    cmp().setOwn('status', known('WATCHED'));
    await fixture.whenStable();
    const card = el().querySelector('app-entry-card')!;
    expect(card.textContent).toContain('Heat');
    expect(card.textContent).toContain('1995');
    expect(card.textContent).toContain('Watched');
    expect(card.textContent).toContain('Crime');
    expect(card.querySelector('img')?.getAttribute('src')).toBe('https://image.tmdb.org/t/p/w154/heat.jpg');
  });

  it('normal mode has no hide toggle', async () => {
    await render(HEAT_PREVIEW);
    expect(el().querySelector('.hide-toggle')).toBeNull();
    expect(el().textContent).not.toMatch(/hidden/i);
    cmp().setOwn('status', known('WATCHED'));
    cmp().submit();
    expect(emitted[0]).not.toHaveProperty('hidden');
  });

  it.runIf(FULL_BUILD)('full mode has the toggle and always sends hidden', async () => {
    await render({ ...HEAT_PREVIEW, hidden: false } as TmdbValues, [...TMDB_FIELDS, HIDDEN_FIELD]);
    expect(el().querySelector('.hide-toggle')).not.toBeNull();
    cmp().setOwn('status', known('WATCHED'));
    cmp().submit();
    expect(emitted[0]).toMatchObject({ hidden: false });
  });

  it.runIf(!FULL_BUILD)('the normal build has no toggle even for a full-mode preview', async () => {
    await render({ ...HEAT_PREVIEW, hidden: true } as TmdbValues, [...TMDB_FIELDS, HIDDEN_FIELD]);
    expect(el().querySelector('.hide-toggle')).toBeNull();
  });

  it.runIf(FULL_BUILD)('full mode: a pre-ticked toggle sends hidden, can be unticked, and a new title starts at its default again', async () => {
    const flagged = { ...HEAT_PREVIEW, hidden: true } as TmdbValues;
    await render(flagged, [...TMDB_FIELDS, HIDDEN_FIELD]);
    const toggle = () => el().querySelector('.hide-toggle button') as HTMLButtonElement;
    expect(toggle().getAttribute('aria-checked')).toBe('true');
    cmp().setOwn('status', known('WATCHED'));
    cmp().submit();
    expect(emitted[0]).toMatchObject({ hidden: true });

    toggle().click();
    fixture.detectChanges();
    expect(toggle().getAttribute('aria-checked')).toBe('false');
    cmp().submit();
    expect(emitted[1]).toMatchObject({ hidden: false });

    // another title with the same default: ticked again
    fixture.componentRef.setInput('tmdb', { ...flagged, tmdbId: 950 });
    fixture.detectChanges();
    await fixture.whenStable();
    expect(toggle().getAttribute('aria-checked')).toBe('true');
  });

  it('offers the cast with nothing ticked and sends the ticked roles as addCast', async () => {
    await render({ ...HEAT_PREVIEW, cast: TEST_CAST });
    expect(el().querySelector('[data-row=cast] app-cast-picker')).not.toBeNull();
    cmp().setOwn('status', known('WATCHED'));
    expect(cmp().submit()).toBe(true);
    expect(emitted[0].addCast).toBeUndefined();

    const picker = fixture.debugElement.query((d) => d.name === 'app-cast-picker').componentInstance;
    const wirt = { tmdbPersonId: 7, tmdbCharacter: 'Wirt', character: 'Wirt', voice: true };
    picker.choiceChange.emit({ addCast: [wirt], removeCast: [] });
    expect(cmp().submit()).toBe(true);
    expect(emitted[1].addCast).toEqual([wirt]);
    expect(emitted[1].removeCast).toBeUndefined();

    // a new title starts over
    fixture.componentRef.setInput('tmdb', { ...HEAT_PREVIEW, cast: TEST_CAST });
    fixture.detectChanges();
    cmp().setOwn('status', known('WATCHED'));
    expect(cmp().submit()).toBe(true);
    expect(emitted[2].addCast).toBeUndefined();
  });

  it('has no cast section without a cast', async () => {
    await render(HEAT_PREVIEW);
    expect(el().querySelector('[data-row=cast]')).toBeNull();
  });
});

describe('TmdbPreviewComponent: the composer (step 15)', () => {
  let fixture: ComponentFixture<TmdbPreviewComponent>;
  let emitted: EntryRequest[];

  async function render(tmdb: TmdbValues) {
    fixture = TestBed.createComponent(TmdbPreviewComponent);
    fixture.componentRef.setInput('fields', [...TMDB_FIELDS, COMPOSER]);
    fixture.componentRef.setInput('tmdb', tmdb);
    emitted = [];
    fixture.componentInstance.saved.subscribe((r) => emitted.push(r));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const cmp = () => fixture.componentInstance;
  const row = (key: string) => cmp().rows().find((r) => r.field.key === key)!;
  const two = { ...BREAKING_BAD_PREVIEW, composers: [{ tmdbPersonId: 278, name: 'Gustavo Santaolalla' }, { tmdbPersonId: 1639821, name: 'David Fleming' }] };

  it("takes TMDB's composer by default and sends it by TMDB person id", async () => {
    await render({ ...HEAT_PREVIEW, composers: [{ tmdbPersonId: 5581, name: 'Elliot Goldenthal' }] });
    expect(row('composer').applied).toBe(true);
    expect(el().querySelector('[data-tmdb-value=composer]')?.textContent).toContain('Elliot Goldenthal');
    expect(el().querySelector('select.composer-choice')).toBeNull();
    expect(cmp().card().composer).toBe('Elliot Goldenthal');
    cmp().setOwn('status', known('WATCHED'));
    expect(cmp().submit()).toBe(true);
    expect(emitted[0].tmdbComposerId).toBe(5581);
    expect(emitted[0].composer).toBeUndefined();
  });

  it('offers a choice when TMDB lists several composers', async () => {
    await render(two);
    const select = el().querySelector('select.composer-choice') as HTMLSelectElement;
    expect([...select.options].map((o) => o.textContent?.trim())).toEqual(['Gustavo Santaolalla', 'David Fleming']);
    select.value = '1';
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(row('composer').tmdbText).toBe('David Fleming');
    cmp().setOwn('status', known('WATCHED'));
    cmp().submit();
    expect(emitted[0].tmdbComposerId).toBe(1639821);
  });

  it('unticked, the composer is typed by hand and sent by name', async () => {
    await render(two);
    cmp().setApplied(row('composer'), false);
    fixture.detectChanges();
    expect(el().querySelector('[data-row=composer] app-reference-input')).not.toBeNull();
    cmp().setOwn('composer', known('Someone Else'));
    cmp().setOwn('status', known('WATCHED'));
    cmp().submit();
    expect(emitted[0].composer).toBe('Someone Else');
    expect(emitted[0].tmdbComposerId).toBeUndefined();
  });

  it('without a TMDB composer the row is an empty input and nothing is sent', async () => {
    await render(HEAT_PREVIEW);
    expect(row('composer').tmdb).toBeUndefined();
    cmp().setOwn('status', known('WATCHED'));
    cmp().submit();
    expect(emitted[0].composer).toBeUndefined();
    expect(emitted[0].tmdbComposerId).toBeUndefined();
  });
});

describe('TmdbPreviewComponent: the trailer (step 16)', () => {
  let fixture: ComponentFixture<TmdbPreviewComponent>;
  let emitted: EntryRequest[];
  let played: string[];

  async function render(tmdb: TmdbValues) {
    fixture = TestBed.createComponent(TmdbPreviewComponent);
    fixture.componentRef.setInput('fields', [...TMDB_FIELDS, TRAILER]);
    fixture.componentRef.setInput('tmdb', tmdb);
    emitted = [];
    played = [];
    fixture.componentInstance.saved.subscribe((r) => emitted.push(r));
    fixture.componentInstance.trailerPreview.subscribe((k) => played.push(k));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const cmp = () => fixture.componentInstance;
  const row = (key: string) => cmp().rows().find((r) => r.field.key === key)!;

  it("takes TMDB's trailer by default, shows its link and previews it", async () => {
    await render({ ...HEAT_PREVIEW, trailer: '14oNcFxiVaQ' });
    expect(row('trailer').applied).toBe(true);
    expect(el().querySelector('[data-tmdb-value=trailer]')?.textContent).toContain(
      'https://www.youtube.com/watch?v=14oNcFxiVaQ',
    );
    (el().querySelector('[data-row=trailer] button.trailer-preview') as HTMLButtonElement).click();
    expect(played).toEqual(['14oNcFxiVaQ']);
    cmp().setOwn('status', known('WATCHED'));
    for (const key of ['rating']) {
      cmp().setOwn(key, UNKNOWN);
    }
    cmp().submit();
    expect(emitted[0].trailer).toBe('14oNcFxiVaQ');
  });

  it('unticked, a typed link is previewed and sent as its key', async () => {
    await render({ ...HEAT_PREVIEW, trailer: '14oNcFxiVaQ' });
    cmp().setApplied(row('trailer'), false);
    fixture.detectChanges();
    await fixture.whenStable();
    const input = el().querySelector('[data-row=trailer] app-trailer-input input') as HTMLInputElement;
    input.value = 'https://youtu.be/dQw4w9WgXcQ';
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    (el().querySelector('[data-row=trailer] app-trailer-input button.preview') as HTMLButtonElement).click();
    expect(played).toEqual(['dQw4w9WgXcQ']);
    cmp().setOwn('status', known('WATCHED'));
    cmp().setOwn('rating', UNKNOWN);
    cmp().submit();
    expect(emitted[0].trailer).toBe('dQw4w9WgXcQ');
  });

  it('without a TMDB trailer the row is an empty link input and nothing is sent', async () => {
    await render(HEAT_PREVIEW);
    expect(row('trailer').tmdb).toBeUndefined();
    expect(el().querySelector('[data-row=trailer] button.trailer-preview')).toBeNull();
    cmp().setOwn('status', known('WATCHED'));
    cmp().setOwn('rating', UNKNOWN);
    cmp().submit();
    expect(emitted[0].trailer).toBeUndefined();
  });
});
