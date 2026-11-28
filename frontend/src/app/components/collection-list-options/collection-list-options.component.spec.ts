import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Collection } from '../../models/collection.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { filterListOptions, listOptionParams } from '../../utils/collection-list-options';
import { CollectionListOptionsComponent, LIST_OPTIONS_OFFERED } from './collection-list-options.component';

@Component({
  imports: [CollectionListOptionsComponent],
  template: `<app-collection-list-options [params]="params()" (changed)="changes.push($event)" />`,
})
class Host {
  readonly params = signal<Record<string, string>>({});
  readonly changes: Record<string, string | null>[] = [];
}

const url = (values: Record<string, string>) => ({ get: (name: string) => values[name] ?? null });
const base = { parentIds: [], topLevel: true, memberCount: 1, childCount: 0, entryCount: 1 };
const visible = { ...base, id: '1', name: 'Marvel' } as Collection;
const flagged = { ...base, id: '2', name: 'Late night', hidden: true } as Collection;

describe('CollectionListOptionsComponent', () => {
  it.runIf(!FULL_BUILD)('the normal build renders nothing, reads no option and leaves every collection in view', async () => {
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.params.set({ hidden: '1' });
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).querySelector('app-collection-list-options')?.innerHTML).toBe('');
    expect(LIST_OPTIONS_OFFERED).toBe(false);
    expect(listOptionParams(url({ hidden: '1' }))).toEqual({});
    expect(filterListOptions([visible, flagged], { hidden: '1' })).toHaveLength(2);
  });

  it.runIf(FULL_BUILD)('the full build: the Only hidden chip sets and clears hidden=1 and keeps only hidden collections', async () => {
    const fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    const chip = el.querySelector('app-collection-list-options button') as HTMLButtonElement;
    expect(chip.textContent?.trim()).toBe('Only hidden');
    expect(chip.getAttribute('aria-pressed')).toBe('false');
    chip.click();
    expect(fixture.componentInstance.changes).toEqual([{ hidden: '1' }]);

    fixture.componentInstance.params.set({ hidden: '1' });
    await fixture.whenStable();
    expect(chip.getAttribute('aria-pressed')).toBe('true');
    chip.click();
    expect(fixture.componentInstance.changes[1]).toEqual({ hidden: null });

    expect(LIST_OPTIONS_OFFERED).toBe(true);
    expect(listOptionParams(url({ hidden: '1' }))).toEqual({ hidden: '1' });
    expect(listOptionParams(url({}))).toEqual({});
    expect(filterListOptions([visible, flagged], { hidden: '1' })).toEqual([flagged]);
    expect(filterListOptions([visible, flagged], {})).toHaveLength(2);
  });
});
