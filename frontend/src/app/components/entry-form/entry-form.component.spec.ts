import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { EntryRequest } from '../../models/entry.model';
import { FieldDef, FieldValue } from '../../models/field.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { FULL_FIELDS, NORMAL_FIELDS, fullEntry } from '../../testing/test-entries';
import { MISSING, UNKNOWN, known } from '../../utils/field-values';
import { EntryFormComponent, LabelSearch } from './entry-form.component';
import { COMPOSER } from '../../testing/test-fields';

@Component({
  imports: [EntryFormComponent],
  template: `<app-entry-form
    type="MOVIE"
    [fields]="fields()"
    [creating]="creating()"
    [initial]="initial()"
    [source]="source()"
    [only]="only()"
    (saved)="saved.set($event)"
    (labelSearch)="searched.set($event)"
  />`,
})
class Host {
  readonly fields = signal<FieldDef[]>([]);
  readonly creating = signal(false);
  readonly initial = signal<Record<string, FieldValue>>({});
  readonly source = signal<object | null>(null);
  readonly only = signal<string[] | null>(null);
  readonly saved = signal<EntryRequest | null>(null);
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
    expect(errors).toEqual(expect.arrayContaining(['title', 'originalTitle', 'releaseDate', 'runtimeMinutes', 'status']));
    expect(errors).not.toContain('posterPath');
    expect(host.saved()).toBeNull();

    for (const key of ['originalTitle', 'description', 'releaseDate', 'runtimeMinutes']) {
      form().set(key, UNKNOWN);
    }
    form().set('title', known('Heat'));
    form().set('status', known('WATCHED'));
    form().set('tag', known(['crime']));
    expect(form().submit()).toBe(true);
    expect(host.saved()).toEqual({
      type: 'MOVIE',
      title: 'Heat',
      status: 'WATCHED',
      tags: ['crime'],
      unknownFields: ['originalTitle', 'description', 'releaseDate', 'runtimeMinutes'],
    });
    expect(host.saved()).not.toHaveProperty('hidden');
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
    expect(host.saved()).toMatchObject({ hidden: false });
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
