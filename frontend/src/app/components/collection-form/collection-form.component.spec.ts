import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Collection } from '../../models/collection.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { CollectionFormValue } from '../../utils/collection-form';
import { CollectionFormComponent } from './collection-form.component';

function col(id: string, name: string, parentIds: string[] = [], extra: object = {}): Collection {
  return { id, name, parentIds, topLevel: parentIds.length === 0, memberCount: 2, childCount: 0, entryCount: 2, ...extra };
}

const sagas = col('sagas', 'Sagas');
const marvel = col('marvel', 'Marvel', ['sagas'], { description: 'Heroes' });
const phase1 = col('p1', 'Phase 1', ['marvel']);
const comfort = col('comfort', 'Comfort');
const lateNight = col('late', 'Late night', [], { hidden: true });
const all = [sagas, marvel, phase1, comfort, lateNight];

@Component({
  imports: [CollectionFormComponent],
  template: `<app-collection-form
    [collection]="collection()"
    [collections]="collections()"
    [parent]="parent()"
    [draft]="draft()"
    [errors]="errors()"
    [busy]="busy()"
    submitLabel="Next"
    (submitted)="values.push($event)"
    (cancelled)="cancels = cancels + 1"
  />`,
})
class Host {
  readonly collection = signal<Collection | null>(null);
  readonly collections = signal<Collection[]>(all);
  readonly parent = signal<Collection | null>(null);
  readonly draft = signal<CollectionFormValue | null>(null);
  readonly errors = signal<Record<string, string>>({});
  readonly busy = signal(false);
  readonly values: CollectionFormValue[] = [];
  cancels = 0;
}

describe('CollectionFormComponent', () => {
  let fixture: ComponentFixture<Host>;
  let host: Host;
  const el = () => fixture.nativeElement as HTMLElement;
  const nameInput = () => el().querySelector('input[name=name]') as HTMLInputElement;
  const chipNames = () => [...el().querySelectorAll('.chip-name')].map((e) => e.textContent?.trim());
  const picker = () => el().querySelector('app-collection-picker input') as HTMLInputElement;

  beforeEach(async () => {
    fixture = TestBed.createComponent(Host);
    host = fixture.componentInstance;
    await fixture.whenStable();
  });

  async function type(input: HTMLInputElement | HTMLTextAreaElement, text: string): Promise<void> {
    input.value = text;
    input.dispatchEvent(new Event('input'));
    await fixture.whenStable();
  }

  async function submit(): Promise<void> {
    (el().querySelector('button.submit') as HTMLButtonElement).click();
    await fixture.whenStable();
  }

  async function pickParent(text: string): Promise<void> {
    picker().dispatchEvent(new Event('focus'));
    await type(picker(), text);
    (el().querySelector('[role=option]') as HTMLElement).click();
    await fixture.whenStable();
  }

  it('creates: top level to start with, the submit label and cancel come from the opener', async () => {
    expect(el().querySelector('.top-level')?.textContent).toBe('Top level');
    expect(el().querySelector('button.submit')?.textContent?.trim()).toBe('Next');
    (el().querySelector('button.cancel') as HTMLButtonElement).click();
    expect(host.cancels).toBe(1);
    expect(el().querySelector('textarea')?.getAttribute('rows')).toBe('4');
  });

  it('refuses an empty name in the browser, with the error and the focus on the name', async () => {
    await type(nameInput(), '   ');
    await submit();
    expect(host.values).toEqual([]);
    expect(el().querySelector('[data-error-for=name]')?.textContent?.trim()).toBe('Name is required.');
    expect(nameInput().getAttribute('aria-invalid')).toBe('true');
    expect(document.activeElement).toBe(nameInput());
    await type(nameInput(), 'x');
    expect(el().querySelector('[data-error-for=name]')).toBeNull();
  });

  it('hands over the trimmed values and the chosen parents', async () => {
    await type(nameInput(), '  Comfort watches ');
    await type(el().querySelector('textarea') as HTMLTextAreaElement, ' Cosy ');
    await pickParent('sagas');
    expect(chipNames()).toEqual(['Sagas']);
    await submit();
    expect(host.values).toEqual([{ name: 'Comfort watches', description: 'Cosy', parentIds: ['sagas'], extras: {} }]);
  });

  it('removes a chosen parent with its × and falls back to Top level', async () => {
    await pickParent('sagas');
    (el().querySelector('.chip-remove') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(el().querySelector('.chip-remove')).toBeNull();
    expect(el().querySelector('.top-level')).not.toBeNull();
  });

  it('an edit starts from the collection and never offers the collection itself or its descendants as a parent', async () => {
    host.collection.set(marvel);
    await fixture.whenStable();
    expect(nameInput().value).toBe('Marvel');
    expect((el().querySelector('textarea') as HTMLTextAreaElement).value).toBe('Heroes');
    expect(chipNames()).toEqual(['Sagas']);
    expect(el().querySelector('.chip-remove')?.getAttribute('aria-label')).toBe('Remove from Sagas');
    picker().dispatchEvent(new Event('focus'));
    await fixture.whenStable();
    const offered = [...el().querySelectorAll('[role=option] .name')].map((e) => e.getAttribute('data-name'));
    expect(offered).not.toContain('Marvel');
    expect(offered).not.toContain('Phase 1');
    expect(offered).not.toContain('Sagas');
    expect(offered).toContain('Comfort');
  });

  it('notes a same-named sub-collection of a chosen parent without blocking the submit', async () => {
    await pickParent('marvel');
    await type(nameInput(), 'phase 1');
    expect(el().querySelector('.note')?.textContent?.trim()).toBe('A collection with this name is already in Marvel.');
    await submit();
    expect(host.values).toHaveLength(1);
  });

  it('shows the server errors under their rows and moves the focus to the first', async () => {
    host.errors.set({ name: 'is too long', parentIds: 'is not a collection', members: 'add at least one entry or collection' });
    await fixture.whenStable();
    expect(el().querySelector('[data-error-for=name]')?.textContent?.trim()).toBe('is too long');
    expect(el().querySelector('[data-error-for=parentIds]')?.textContent?.trim()).toBe('is not a collection');
    expect(el().querySelector('.form-error.general')?.textContent?.trim()).toBe('add at least one entry or collection');
    expect(document.activeElement).toBe(nameInput());
  });

  it('shows a parentIds[n] error on the In row', async () => {
    host.errors.set({ 'parentIds[0]': 'is not a collection' });
    await fixture.whenStable();
    expect(el().querySelector('[data-row=parents] [data-error-for]')?.textContent?.trim()).toBe('is not a collection');
  });

  it('waits while busy', async () => {
    host.busy.set(true);
    await fixture.whenStable();
    expect((el().querySelector('button.submit') as HTMLButtonElement).disabled).toBe(true);
  });

  it('starts from a draft (the wizard step reopened with Back)', async () => {
    host.draft.set({ name: 'Draft', description: 'D', parentIds: ['sagas'], extras: {} });
    await fixture.whenStable();
    expect(nameInput().value).toBe('Draft');
    expect(chipNames()).toEqual(['Sagas']);
  });

  it('a new sub-collection starts inside its parent', async () => {
    host.parent.set(marvel);
    await fixture.whenStable();
    expect(chipNames()).toEqual(['Marvel']);
    await type(nameInput(), 'Phase 3');
    await submit();
    expect(host.values[0].parentIds).toEqual(['marvel']);
  });

  it.runIf(!FULL_BUILD)('the normal build has no create options and sends no extras', async () => {
    expect(el().querySelector('app-collection-form-options')?.innerHTML).toBe('');
    await type(nameInput(), 'X');
    await submit();
    expect(host.values[0].extras).toEqual({});
  });

  it.runIf(FULL_BUILD)('the full build: a create has the Hidden switch, which sends the flag and drops parents that no longer fit', async () => {
    const toggle = () => el().querySelector('app-collection-form-options [role=switch]') as HTMLButtonElement;
    expect(toggle().getAttribute('aria-checked')).toBe('false');
    await pickParent('comfort');
    expect(chipNames()).toEqual(['Comfort']);
    toggle().click();
    await fixture.whenStable();
    // a hidden collection may only be inside hidden ones
    expect(chipNames()).toEqual([]);
    picker().dispatchEvent(new Event('focus'));
    await fixture.whenStable();
    expect([...el().querySelectorAll('[role=option] .name')].map((e) => e.getAttribute('data-name'))).toEqual(['Late night']);
    await type(nameInput(), 'Secret');
    await submit();
    expect(host.values[0].extras).toEqual({ hidden: true });
  });

  it.runIf(FULL_BUILD)('the full build: a sub-collection takes its parent\'s flag, locked, and an edit has no switch', async () => {
    host.parent.set(lateNight);
    await fixture.whenStable();
    const toggle = el().querySelector('app-collection-form-options [role=switch]') as HTMLButtonElement;
    expect(toggle.getAttribute('aria-checked')).toBe('true');
    expect(toggle.disabled).toBe(true);
    await type(nameInput(), 'Deeper');
    await submit();
    expect(host.values[0]).toMatchObject({ parentIds: ['late'], extras: { hidden: true } });

    host.parent.set(null);
    host.collection.set(lateNight);
    await fixture.whenStable();
    expect(el().querySelector('app-collection-form-options')).toBeNull();
  });
});
