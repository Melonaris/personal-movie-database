import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { Collection } from '../../models/collection.model';
import { FULL_BUILD } from '../../testing/build-variant';
import {
  CollectionPickDialogComponent,
  CollectionPickDialogData,
  collectionPickDialogConfig,
  collectionPickHeading,
} from './collection-pick-dialog.component';

function col(id: string, name: string, extra: object = {}): Collection {
  return { id, name, parentIds: [], topLevel: true, memberCount: 2, childCount: 0, entryCount: 2, ...extra };
}

const comfort = col('comfort', 'Comfort');
const marvel = col('marvel', 'Marvel');
const lateNight = col('late', 'Late night', { hidden: true });

describe('CollectionPickDialogComponent', () => {
  const close = vi.fn();

  async function render(data: Partial<CollectionPickDialogData> = {}) {
    close.mockReset();
    const full: CollectionPickDialogData = {
      name: 'Dune',
      subject: { kind: 'entry', item: { id: 'e1' } },
      collections: [comfort, marvel, lateNight],
      ...data,
    };
    TestBed.configureTestingModule({
      providers: [
        { provide: MAT_DIALOG_DATA, useValue: full },
        { provide: MatDialogRef, useValue: { close } },
      ],
    });
    const fixture = TestBed.createComponent(CollectionPickDialogComponent);
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    const input = el.querySelector('input') as HTMLInputElement;
    const type = async (text: string) => {
      input.value = text;
      input.dispatchEvent(new Event('input'));
      await fixture.whenStable();
    };
    const options = () => [...el.querySelectorAll('[role=option]')] as HTMLElement[];
    return { fixture, el, input, type, options, full };
  }

  it('is named by the item and its config is the centred 440 px dialog that focuses the picker', () => {
    expect(collectionPickHeading('Dune')).toBe('Add "Dune" to a collection');
    expect(
      collectionPickDialogConfig({ name: 'Dune', subject: { kind: 'entry', item: null }, collections: [] }),
    ).toMatchObject({ width: '440px', ariaLabel: 'Add "Dune" to a collection', autoFocus: 'first-tabbable' });
  });

  it('shows the heading and an open picker with Cancel', async () => {
    const { el } = await render();
    expect(el.querySelector('.heading')?.textContent).toBe('Add "Dune" to a collection');
    expect(el.querySelector('app-collection-picker [role=combobox]')).not.toBeNull();
    (el.querySelector('.cancel') as HTMLButtonElement).click();
    expect(close).toHaveBeenCalledWith();
  });

  it('closes with the picked collection', async () => {
    const { type, options } = await render();
    await type('mar');
    options()[0].click();
    expect(close).toHaveBeenCalledWith({ kind: 'existing', collection: marvel });
  });

  it('does not offer the excluded collections', async () => {
    const { type, options } = await render({ exclude: ['marvel'] });
    await type('mar');
    expect(options().some((o) => o.getAttribute('aria-label') === 'Marvel')).toBe(false);
  });

  it('offers New collection when no name matches and closes with its name', async () => {
    const { type, options } = await render();
    await type('Weekend');
    expect(options()).toHaveLength(1);
    expect(options()[0].getAttribute('aria-label')).toBe('New collection Weekend');
    options()[0].click();
    expect(close).toHaveBeenCalledTimes(1);
    expect(close.mock.calls[0][0]).toMatchObject({ kind: 'new', name: 'Weekend' });
  });

  it.runIf(!FULL_BUILD)('the normal build offers every collection and a new one carries no flag', async () => {
    const { type, options } = await render({ subject: { kind: 'entry', item: { id: 'e1', hidden: true } } });
    await type('late');
    expect(options()[0].getAttribute('aria-label')).toBe('Late night');
    await type('Fresh');
    options()[0].click();
    expect(close.mock.calls[0][0]).toEqual({ kind: 'new', name: 'Fresh', properties: {} });
  });

  it.runIf(FULL_BUILD)('the full build offers a hidden entry only hidden collections and a new one takes its flag', async () => {
    const { type, options } = await render({ subject: { kind: 'entry', item: { id: 'e1', hidden: true } } });
    await type('late');
    expect(options().map((o) => o.getAttribute('aria-label'))).toEqual(['Late night', 'New collection late']);
    await type('');
    expect(options().map((o) => o.getAttribute('aria-label'))).toEqual(['Late night']);
    await type('Fresh');
    options()[0].click();
    expect(close.mock.calls[0][0]).toEqual({ kind: 'new', name: 'Fresh', properties: { hidden: true } });
  });

  it.runIf(FULL_BUILD)('the full build offers a normal collection only normal ones, a normal entry every one', async () => {
    const asCollection = await render({ subject: { kind: 'collection', item: comfort } });
    await asCollection.type('a');
    expect(asCollection.options().map((o) => o.getAttribute('aria-label'))).not.toContain('Late night');
    TestBed.resetTestingModule();
    const asEntry = await render({ subject: { kind: 'entry', item: { id: 'e1' } } });
    await asEntry.type('late');
    expect(asEntry.options().map((o) => o.getAttribute('aria-label'))).toContain('Late night');
  });
});
