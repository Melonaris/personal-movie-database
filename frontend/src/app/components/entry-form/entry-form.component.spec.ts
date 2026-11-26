import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { EntryRequest } from '../../models/entry.model';
import { EntryType } from '../../models/field.model';
import { FieldDef, FieldValue } from '../../models/field.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { FULL_FIELDS, NORMAL_FIELDS, fullEntry } from '../../testing/test-entries';
import { MISSING, UNKNOWN, known } from '../../utils/field-values';
import { CreatedEntry, EntryFormComponent, LabelSearch } from './entry-form.component';
import { COMPOSER, CREATOR, DIRECTOR, NETWORK, RATING, STUDIO, TRAILER } from '../../testing/test-fields';

@Component({
  imports: [EntryFormComponent],
  template: `<app-entry-form
    [type]="type()"
    [fields]="fields()"
    [creating]="creating()"
    [initial]="initial()"
    [source]="source()"
    [only]="only()"
    (saved)="saved.set($event)"
    (created)="created.set($event)"
    (labelSearch)="searched.set($event)"
    (trailerPreview)="played.set($event)"
  />`,
})
class Host {
  readonly fields = signal<FieldDef[]>([]);
  readonly type = signal<EntryType>('MOVIE');
  readonly creating = signal(false);
  readonly initial = signal<Record<string, FieldValue>>({});
  readonly source = signal<object | null>(null);
  readonly only = signal<string[] | null>(null);
  readonly saved = signal<EntryRequest | null>(null);
  readonly created = signal<CreatedEntry | null>(null);
  readonly played = signal<string | null>(null);
  readonly searched = signal<LabelSearch | null>(null);
}

describe('EntryFormComponent', () => {
  let fixture: ComponentFixture<Host>;
  let host: Host;

  async function render(fields: FieldDef[], setup: (h: Host) => void = () => undefined) {
    fixture = TestBed.createComponent(Host);
    host = fixture.componentInstance;
    host.fields.set(fields);
    setup(host);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const form = () => fixture.debugElement.children[0].componentInstance as EntryFormComponent;

  it('renders one input per editable field of the type, from the field list', async () => {
    await render(NORMAL_FIELDS);
    const keys = [...el().querySelectorAll('[data-field]')].map((e) => e.getAttribute('data-field'));
    // movie fields only; no series-only fields and no read-only computed fields
    expect(keys).toContain('runtimeMinutes');
    expect(keys).toContain('tag');
    expect(keys).not.toContain('seriesStatus');
    expect(keys).not.toContain('lastWatched');
  });

  it('only renders the given fields, e.g. the missing fields of a task', async () => {
    await render(NORMAL_FIELDS, (h) => h.only.set(['description', 'releaseDate']));
    const keys = [...el().querySelectorAll('[data-field]')].map((e) => e.getAttribute('data-field'));
    expect(new Set(keys)).toEqual(new Set(['description', 'releaseDate']));
  });

  it('create requires every field that needs input to be filled or unknown', async () => {
    await render(NORMAL_FIELDS, (h) => h.creating.set(true));
    expect(form().submit()).toBe(false);
    await fixture.whenStable();
    const errors = [...el().querySelectorAll('[data-error-for]')].map((e) => e.getAttribute('data-error-for'));
    expect(errors).toEqual(expect.arrayContaining(['title', 'originalTitle', 'releaseDate', 'runtimeMinutes']));
    // Watchlist and an Unknown rating are the start values; the poster never needs input
    expect(errors).not.toContain('status');
    expect(errors).not.toContain('rating');
    expect(errors).not.toContain('posterPath');
    expect(host.created()).toBeNull();

    for (const key of ['originalTitle', 'description', 'releaseDate', 'runtimeMinutes']) {
      form().set(key, UNKNOWN);
    }
    form().set('title', known('Heat'));
    form().set('status', known('WATCHED'));
    form().set('tag', known(['crime']));
    expect(form().submit()).toBe(true);
    expect(host.created()?.request).toEqual({
      type: 'MOVIE',
      title: 'Heat',
      status: 'WATCHED',
      tags: ['crime'],
      lastWatchedOn: '2000-01-01',
      unknownFields: ['originalTitle', 'description', 'releaseDate', 'runtimeMinutes'],
    });
    expect(host.created()?.start).toBeNull();
    expect(host.saved()).toBeNull();
    expect(host.created()?.request).not.toHaveProperty('hidden');
  });

  it('edit sends only changed fields and allows clearing', async () => {
    await render(NORMAL_FIELDS, (h) =>
      h.initial.set({ title: known('Heat'), description: known('A heist.'), status: known('WATCHED') }),
    );
    form().set('description', MISSING);
    expect(form().submit()).toBe(true);
    expect(host.saved()).toEqual({ description: null });
  });

  it('has no hide toggle in normal mode', async () => {
    await render(NORMAL_FIELDS);
    expect(el().querySelector('.hide-toggle')).toBeNull();
    expect(el().querySelector('[data-field=hidden]')).toBeNull();
    expect(el().textContent).not.toMatch(/hidden/i);
  });

  it.runIf(FULL_BUILD)('full mode shows the toggle and sends hidden when it changed', async () => {
    await render(FULL_FIELDS, (h) => {
      h.initial.set({ title: known('Heat') });
      h.source.set(fullEntry('e1', 'Heat', false));
    });
    // the hidden field itself is the toggle, not a generated input
    expect(el().querySelector('[data-field=hidden]')).toBeNull();
    expect(form().submit()).toBe(true);
    expect(host.saved()).toEqual({});
    const toggle = el().querySelector('.hide-toggle button') as HTMLButtonElement;
    toggle.click();
    await fixture.whenStable();
    expect(form().submit()).toBe(true);
    expect(host.saved()).toEqual({ hidden: true });
  });

  it.runIf(FULL_BUILD)('full mode: a new entry always says whether it is hidden; the quick fill has no toggle', async () => {
    await render(FULL_FIELDS, (h) => h.creating.set(true));
    expect(el().querySelector('.hide-toggle')).not.toBeNull();
    for (const key of ['originalTitle', 'description', 'releaseDate', 'runtimeMinutes']) {
      form().set(key, UNKNOWN);
    }
    form().set('title', known('Heat'));
    form().set('status', known('WATCHED'));
    expect(form().submit()).toBe(true);
    expect(host.created()?.request).toMatchObject({ hidden: false });
    host.only.set(['description']);
    await fixture.whenStable();
    expect(el().querySelector('.hide-toggle')).toBeNull();
  });

  it.runIf(!FULL_BUILD)('the normal build has no toggle even with full-mode data', async () => {
    await render(FULL_FIELDS, (h) => h.source.set(fullEntry('e1', 'Heat', true)));
    expect(el().querySelector('.hide-toggle')).toBeNull();
  });

  it('passes label searches up to the page', async () => {
    await render(NORMAL_FIELDS);
    const input = el().querySelector('[data-field=tag] input') as HTMLInputElement;
    input.value = 'cri';
    input.dispatchEvent(new Event('input'));
    await vi.waitFor(() => expect(host.searched()).toEqual({ kind: 'tag', query: 'cri' }));
  });
});

describe('EntryFormComponent: the composer (step 15)', () => {
  let fixture: ComponentFixture<Host>;
  let host: Host;

  async function render(initial: Record<string, FieldValue> = {}) {
    fixture = TestBed.createComponent(Host);
    host = fixture.componentInstance;
    host.fields.set([...NORMAL_FIELDS, COMPOSER]);
    host.initial.set(initial);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const form = () => fixture.debugElement.children[0].componentInstance as EntryFormComponent;

  it('renders the composer as a name input with suggestions', async () => {
    await render();
    expect(el().querySelector('app-reference-input [data-field=composer]')).not.toBeNull();
  });

  it('sends a changed composer by name and a cleared one as null', async () => {
    await render({ title: known('Heat'), composer: known('Howard Shore') });
    form().set('composer', known('Hans Zimmer'));
    form().submit();
    expect(host.saved()).toEqual({ composer: 'Hans Zimmer' });
    form().set('composer', MISSING);
    form().submit();
    expect(host.saved()).toEqual({ composer: null });
  });

  it('asks for composer suggestions as a labelSearch of kind composer', async () => {
    await render();
    vi.useFakeTimers();
    try {
      const input = el().querySelector('input.reference-text') as HTMLInputElement;
      input.value = 'sho';
      input.dispatchEvent(new Event('input'));
      vi.advanceTimersByTime(200);
      expect(host.searched()).toEqual({ kind: 'composer', query: 'sho' });
    } finally {
      vi.useRealTimers();
    }
  });
});

describe('EntryFormComponent: directors and creators (step 20)', () => {
  let fixture: ComponentFixture<Host>;
  let host: Host;

  async function render(type: EntryType, initial: Record<string, FieldValue> = {}) {
    fixture = TestBed.createComponent(Host);
    host = fixture.componentInstance;
    host.fields.set([...NORMAL_FIELDS, DIRECTOR, CREATOR]);
    host.type.set(type);
    host.initial.set(initial);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const form = () => fixture.debugElement.children[0].componentInstance as EntryFormComponent;
  const chips = () => [...el().querySelectorAll('[data-field=director] .chip')].map((c) => c.getAttribute('data-name'));

  it("shows only the field of the entry's type, as movable chips", async () => {
    await render('MOVIE', { director: known(['Lana Wachowski', 'Lilly Wachowski']) });
    expect(el().querySelector('app-label-chips [data-field=director]')).not.toBeNull();
    expect(el().querySelector('[data-field=creator]')).toBeNull();
    expect(chips()).toEqual(['Lana Wachowski', 'Lilly Wachowski']);
    await render('SERIES');
    expect(el().querySelector('[data-field=creator]')).not.toBeNull();
    expect(el().querySelector('[data-field=director]')).toBeNull();
  });

  it('reorders, removes and adds names and sends the list in order; an empty list is null', async () => {
    await render('MOVIE', { title: known('The Matrix'), director: known(['Lana Wachowski', 'Lilly Wachowski']) });
    (el().querySelector('[data-name="Lilly Wachowski"] .chip-earlier') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(chips()).toEqual(['Lilly Wachowski', 'Lana Wachowski']);
    form().submit();
    expect(host.saved()).toEqual({ directors: ['Lilly Wachowski', 'Lana Wachowski'] });
    (el().querySelector('[data-name="Lana Wachowski"] .chip-remove') as HTMLButtonElement).click();
    (el().querySelector('[data-name="Lilly Wachowski"] .chip-remove') as HTMLButtonElement).click();
    await fixture.whenStable();
    form().submit();
    expect(host.saved()).toEqual({ directors: null });
  });

  it('asks for filmmaker suggestions as a labelSearch of kind filmmaker', async () => {
    await render('SERIES');
    vi.useFakeTimers();
    try {
      const input = el().querySelector('[data-field=creator] input.chip-input') as HTMLInputElement;
      input.value = 'gil';
      input.dispatchEvent(new Event('input'));
      vi.advanceTimersByTime(200);
      expect(host.searched()).toEqual({ kind: 'filmmaker', query: 'gil' });
    } finally {
      vi.useRealTimers();
    }
  });
});

describe('EntryFormComponent: the trailer (step 16)', () => {
  let fixture: ComponentFixture<Host>;
  let host: Host;

  async function render(initial: Record<string, FieldValue> = {}, creating = false) {
    fixture = TestBed.createComponent(Host);
    host = fixture.componentInstance;
    host.fields.set([...NORMAL_FIELDS, TRAILER]);
    host.creating.set(creating);
    host.initial.set(initial);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const form = () => fixture.debugElement.children[0].componentInstance as EntryFormComponent;

  async function type(text: string) {
    const input = el().querySelector('app-trailer-input input') as HTMLInputElement;
    input.value = text;
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  it('renders the trailer as a link input with a Preview button', async () => {
    await render({ title: known('Heat'), trailer: known('dQw4w9WgXcQ') });
    expect(el().querySelector('app-trailer-input [data-field=trailer]')).not.toBeNull();
    expect((el().querySelector('app-trailer-input input') as HTMLInputElement).value).toBe(
      'https://www.youtube.com/watch?v=dQw4w9WgXcQ',
    );
  });

  it('sends a typed link as its key, and a cleared one as null', async () => {
    await render({ title: known('Heat'), trailer: known('dQw4w9WgXcQ') });
    await type('https://www.youtube.com/watch?v=a-b_c-d_e-f&t=1');
    expect(form().submit()).toBe(true);
    expect(host.saved()).toEqual({ trailer: 'a-b_c-d_e-f' });
    await type('');
    form().submit();
    expect(host.saved()).toEqual({ trailer: null });
  });

  it('an unchanged trailer is not sent', async () => {
    await render({ title: known('Heat'), trailer: known('dQw4w9WgXcQ') });
    form().set('title', known('Heat 2'));
    form().submit();
    expect(host.saved()).toEqual({ title: 'Heat 2' });
  });

  it('a bare video key goes through the Save button: the browser does not validate the form (review R81)', async () => {
    await render({ title: known('Heat') });
    expect((el().querySelector('form') as HTMLFormElement).noValidate).toBe(true);
    await type('dQw4w9WgXcQ');
    (el().querySelector('button[type=submit]') as HTMLButtonElement).click();
    expect(host.saved()).toEqual({ trailer: 'dQw4w9WgXcQ' });
  });

  it('refuses to save a link that is not YouTube', async () => {
    await render({ title: known('Heat') });
    await type('https://vimeo.com/76979871');
    expect(form().submit()).toBe(false);
    fixture.detectChanges();
    expect(el().querySelector('[data-error-for=trailer]')?.textContent).toContain('Not a YouTube video link');
    expect(host.saved()).toBeNull();
  });

  it('Preview hands the key of the typed link to the page, before saving', async () => {
    await render({ title: known('Heat') }, true);
    await type('youtu.be/dQw4w9WgXcQ');
    (el().querySelector('app-trailer-input button.preview') as HTMLButtonElement).click();
    expect(host.played()).toBe('dQw4w9WgXcQ');
    expect(host.saved()).toBeNull();
  });

  it('a new entry without a trailer can be saved (it is never a task)', async () => {
    await render({}, true);
    form().set('title', known('Heat'));
    form().set('status', known('WATCHED'));
    for (const key of ['originalTitle', 'releaseDate', 'description', 'runtimeMinutes', 'rating']) {
      form().set(key, UNKNOWN);
    }
    expect(form().submit()).toBe(true);
    expect(host.created()?.request.trailer).toBeUndefined();
  });
});

describe('EntryFormComponent: Add by hand (step 18.11)', () => {
  let fixture: ComponentFixture<Host>;
  let host: Host;

  async function render(type: EntryType = 'MOVIE', creating = true) {
    fixture = TestBed.createComponent(Host);
    host = fixture.componentInstance;
    host.fields.set([...NORMAL_FIELDS, RATING, TRAILER]);
    host.type.set(type);
    host.creating.set(creating);
    host.initial.set({ title: known('Heat') });
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const form = () => fixture.debugElement.children[0].componentInstance as EntryFormComponent;
  const row = (key: string) => el().querySelector(`[data-row=${key}]`) as HTMLElement;
  const statusValues = () => [...row('status').querySelectorAll('.option')].map((o) => (o as HTMLElement).dataset['value']);
  const type = async (selector: string, text: string) => {
    const input = el().querySelector(selector) as HTMLInputElement;
    input.value = text;
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    await fixture.whenStable();
  };
  const pick = async (value: string) => {
    (row('status').querySelector(`[data-value=${value}]`) as HTMLButtonElement).click();
    await fixture.whenStable();
  };
  const fillTheRest = () => {
    for (const key of ['originalTitle', 'description', 'releaseDate', 'runtimeMinutes', 'seriesStatus']) {
      form().set(key, UNKNOWN);
    }
    form().set('tag', known(['crime']));
  };

  it('every field is a row: its label, the input and, where the field can be unknown, the Unknown tick', async () => {
    await render();
    const keys = ['title', 'originalTitle', 'description', 'releaseDate', 'runtimeMinutes', 'rating'];
    for (const f of NORMAL_FIELDS.filter((x) => keys.includes(x.key))) {
      expect(row(f.key).querySelector('.row-label')?.textContent).toBe(f.label);
      const tick = row(f.key).querySelector('input[type=checkbox]');
      expect(tick !== null, f.key).toBe(f.supportsUnknown);
    }
    // the trailer, too, and no switch column
    expect(row('trailer').querySelector('input[type=checkbox]')).not.toBeNull();
    expect(el().querySelector('app-toggle-switch')).toBeNull();
  });

  it('the description is the four-line text area', async () => {
    await render();
    expect(row('description').querySelector('textarea')?.getAttribute('rows')).toBe('4');
  });

  it('the rating starts as Unknown, an empty rating stays Unknown, a typed one is sent', async () => {
    await render();
    const tick = () => row('rating').querySelector('input[type=checkbox]') as HTMLInputElement;
    expect(tick().checked).toBe(true);
    fillTheRest();
    expect(form().submit()).toBe(true);
    expect(host.created()?.request.unknownFields).toContain('rating');
    expect(host.created()?.request.rating).toBeUndefined();

    await type('[data-row=rating] input[type=number]', '8');
    expect(tick().checked).toBe(false);
    expect(form().submit()).toBe(true);
    expect(host.created()?.request.rating).toBe(8);
    expect(host.created()?.request.unknownFields).not.toContain('rating');

    await type('[data-row=rating] input[type=number]', '');
    expect(tick().checked).toBe(true);
    expect(form().submit()).toBe(true);
    expect(host.created()?.request.unknownFields).toContain('rating');
  });

  it('editing keeps an emptied rating missing (a task), not Unknown, and emits saved', async () => {
    await render('MOVIE', false);
    host.initial.set({ title: known('Heat'), rating: known(8) });
    await fixture.whenStable();
    form().set('rating', MISSING);
    expect(form().submit()).toBe(true);
    expect(host.saved()).toEqual({ rating: null });
    expect(host.created()).toBeNull();
  });

  it('a movie has no Watching in the DOM, a series has Watchlist, Watching and Watched', async () => {
    await render('MOVIE');
    expect(statusValues()).toEqual(['WANT_TO_WATCH', 'WATCHED']);
    host.type.set('SERIES');
    await fixture.whenStable();
    expect(statusValues()).toEqual(['WANT_TO_WATCH', 'WATCHING', 'WATCHED']);
  });

  it('Watching shows Season and Episode at 1 and 1, which Create sends as the start (the request says Watchlist)', async () => {
    await render('SERIES');
    expect(el().querySelector('app-start-progress')).toBeNull();
    await pick('WATCHING');
    const inputs = [...row('status').querySelectorAll('app-start-progress input')] as HTMLInputElement[];
    expect(inputs.map((i) => i.value)).toEqual(['1', '1']);
    fillTheRest();
    expect(form().submit()).toBe(true);
    expect(host.created()?.request.status).toBe('WANT_TO_WATCH');
    expect(host.created()?.start).toEqual({ currentSeason: 1, currentEpisode: 1 });

    await type('[data-row=status] input[name=currentSeason]', '2');
    await type('[data-row=status] input[name=currentEpisode]', '5');
    expect(form().submit()).toBe(true);
    expect(host.created()?.start).toEqual({ currentSeason: 2, currentEpisode: 5 });
  });

  it('refuses an Episode below 1 under the row, takes a Season 0 like the watchthrough panel (R96)', async () => {
    await render('SERIES');
    await pick('WATCHING');
    await type('[data-row=status] input[name=currentEpisode]', '0');
    fillTheRest();
    expect(form().submit()).toBe(false);
    fixture.detectChanges();
    expect(row('status').querySelector('[data-error-for=status]')?.textContent).toContain('episode 1 or more');
    expect(host.created()).toBeNull();
    await type('[data-row=status] input[name=currentEpisode]', '3');
    expect(row('status').querySelector('[data-error-for=status]')).toBeNull();
    await type('[data-row=status] input[name=currentSeason]', '0');
    expect(form().submit()).toBe(true);
    expect(host.created()?.start).toEqual({ currentSeason: 0, currentEpisode: 3 });
  });

  it("a rating or episode out of range reaches the form's own message under the row, not the browser's (R81)", async () => {
    await render('SERIES');
    const create = () => (el().querySelector('button[type=submit]') as HTMLButtonElement).click();
    fillTheRest();
    await type('[data-row=rating] input[type=number]', '11');
    create();
    fixture.detectChanges();
    expect(row('rating').querySelector('[data-error-for=rating]')?.textContent).toContain('at most 10');
    expect(host.created()).toBeNull();

    await type('[data-row=rating] input[type=number]', '8');
    await pick('WATCHING');
    await type('[data-row=status] input[name=currentEpisode]', '0');
    create();
    fixture.detectChanges();
    expect(row('status').querySelector('[data-error-for=status]')?.textContent).toContain('episode 1 or more');
    expect(host.created()).toBeNull();
  });

  it('a refused Create moves the focus to the first row with an error (review R86)', async () => {
    await render('SERIES');
    const create = el().querySelector('button[type=submit]') as HTMLButtonElement;
    fillTheRest();
    await type('[data-row=rating] input[type=number]', '11');
    create.focus();
    create.click();
    await fixture.whenStable();
    expect(document.activeElement).toBe(row('rating').querySelector('input[type=number]'));

    await type('[data-row=rating] input[type=number]', '8');
    await pick('WATCHING');
    await type('[data-row=status] input[name=currentEpisode]', '0');
    create.focus();
    create.click();
    await fixture.whenStable();
    // the status row: its first invalid input (Season, both are marked), not the Watching option
    expect(document.activeElement).toBe(row('status').querySelector('input[name=currentSeason]'));
  });

  it('Watched sends no start', async () => {
    await render('SERIES');
    fillTheRest();
    await pick('WATCHED');
    expect(form().submit()).toBe(true);
    expect(host.created()?.request.status).toBe('WATCHED');
    expect(host.created()?.start).toBeNull();
  });

  it('Watched shows the Last watched date, 1 January 2000 by default, sent as lastWatchedOn', async () => {
    await render('MOVIE');
    const date = () => row('status').querySelector('app-last-watched input') as HTMLInputElement | null;
    expect(date()).toBeNull();
    fillTheRest();
    await pick('WATCHED');
    expect(date()?.type).toBe('date');
    expect(date()?.value).toBe('2000-01-01');
    expect(row('status').querySelector('app-last-watched label')?.textContent?.trim()).toBe('Last watched');
    expect(form().submit()).toBe(true);
    expect(host.created()?.request.lastWatchedOn).toBe('2000-01-01');

    await type('[data-row=status] input[name=lastWatchedOn]', '2023-07-14');
    expect(form().submit()).toBe(true);
    expect(host.created()?.request.lastWatchedOn).toBe('2023-07-14');

    await pick('WANT_TO_WATCH');
    expect(date()).toBeNull();
    expect(form().submit()).toBe(true);
    expect(host.created()?.request.lastWatchedOn).toBeUndefined();
  });

  it('an empty Last watched date is refused under the row', async () => {
    await render('SERIES');
    fillTheRest();
    await pick('WATCHED');
    await type('[data-row=status] input[name=lastWatchedOn]', '');
    expect(form().submit()).toBe(false);
    fixture.detectChanges();
    expect(row('status').querySelector('[data-error-for=status]')?.textContent?.trim()).toBe(
      'Enter the day you last watched it.',
    );
    expect(host.created()).toBeNull();
    await type('[data-row=status] input[name=lastWatchedOn]', '2001-02-03');
    expect(row('status').querySelector('[data-error-for=status]')).toBeNull();
    expect(form().submit()).toBe(true);
    expect(host.created()?.request.lastWatchedOn).toBe('2001-02-03');
  });

  it('the edit form has no Last watched date and never sends one', async () => {
    await render('MOVIE', false);
    expect(el().querySelector('app-last-watched')).toBeNull();
    form().set('status', known('WATCHED'));
    expect(form().submit()).toBe(true);
    expect(host.saved()).toEqual({ status: 'WATCHED' });
  });

  it('changing the type to a movie while Watching is picked falls back to Watchlist, with no start', async () => {
    await render('SERIES');
    fillTheRest();
    await pick('WATCHING');
    host.type.set('MOVIE');
    await fixture.whenStable();
    expect(el().querySelector('app-start-progress')).toBeNull();
    const checked = row('status').querySelector('[aria-checked=true]') as HTMLElement;
    expect(checked.dataset['value']).toBe('WANT_TO_WATCH');
    expect(form().submit()).toBe(true);
    expect(host.created()?.request.status).toBe('WANT_TO_WATCH');
    expect(host.created()?.start).toBeNull();
  });

  it('the edit form keeps its select for the status', async () => {
    await render('MOVIE', false);
    expect(row('status').querySelector('app-segmented-control')).toBeNull();
    expect(row('status').querySelector('select')).not.toBeNull();
  });
});

describe('EntryFormComponent: studios and networks (step 21)', () => {
  let fixture: ComponentFixture<Host>;
  let host: Host;
  const el = () => fixture.nativeElement as HTMLElement;
  const form = () => fixture.debugElement.children[0].componentInstance as EntryFormComponent;

  async function render(type: EntryType) {
    fixture = TestBed.createComponent(Host);
    host = fixture.componentInstance;
    host.fields.set([...NORMAL_FIELDS, STUDIO, NETWORK]);
    host.type.set(type);
    host.initial.set({ title: known('Euphoria'), studio: known(['A24']) });
    await fixture.whenStable();
  }

  it('studios are chips for every type, networks for a series only; sent as names', async () => {
    await render('MOVIE');
    expect(el().querySelector('[data-field=studio] input.chip-input')).not.toBeNull();
    expect(el().querySelector('[data-field=network]')).toBeNull();
    await render('SERIES');
    expect(el().querySelector('[data-field=network] input.chip-input')).not.toBeNull();
    form().set('network', known(['AMC']));
    form().submit();
    expect(host.saved()).toEqual({ networks: ['AMC'] });
  });

  it('asks for studio and network suggestions as a labelSearch of their own kind', async () => {
    await render('SERIES');
    vi.useFakeTimers();
    try {
      for (const key of ['studio', 'network']) {
        const input = el().querySelector(`[data-field=${key}] input.chip-input`) as HTMLInputElement;
        input.value = 'a2';
        input.dispatchEvent(new Event('input'));
        vi.advanceTimersByTime(200);
        expect(host.searched()).toEqual({ kind: key, query: 'a2' });
      }
    } finally {
      vi.useRealTimers();
    }
  });
});
