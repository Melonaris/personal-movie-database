import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FULL_BUILD } from '../../testing/build-variant';
import {
  PeopleListOptionsComponent,
  listOptionParams,
  listOptionRequest,
  listOptionWord,
} from './people-list-options.component';

@Component({
  imports: [PeopleListOptionsComponent],
  template: `<app-people-list-options [params]="params()" [items]="items()" (changed)="changes.push($event)" />`,
})
class Host {
  readonly params = signal<Record<string, string>>({});
  readonly items = signal<object[]>([]);
  readonly changes: Record<string, string | null>[] = [];
}

const url = (values: Record<string, string>) => ({ get: (name: string) => values[name] ?? null });
const normalItem = { person: { id: '1', name: 'A' }, entryCount: 1 };
const fullItem = { person: { id: '1', name: 'A', hidden: false }, entryCount: 1, hasHiddenEntries: false };

describe('PeopleListOptionsComponent', () => {
  async function render(items: object[], params: Record<string, string> = {}) {
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.items.set(items);
    fixture.componentInstance.params.set(params);
    await fixture.whenStable();
    return fixture;
  }
  const chip = (el: HTMLElement) => el.querySelector('app-people-list-options button') as HTMLButtonElement | null;

  it('offers nothing for normal-mode data', async () => {
    const fixture = await render([normalItem]);
    expect(chip(fixture.nativeElement)).toBeNull();
  });

  it.runIf(!FULL_BUILD)('the normal build renders, reads, sends and says nothing, even for full-mode data', async () => {
    const fixture = await render([fullItem], { hidden: '1' });
    expect((fixture.nativeElement as HTMLElement).querySelector('app-people-list-options')?.innerHTML).toBe('');
    expect(listOptionParams(url({ hidden: '1' }))).toEqual({});
    expect(listOptionRequest({ hidden: '1' })).toEqual({});
    expect(listOptionWord({ hidden: '1' })).toBeNull();
  });

  it.runIf(FULL_BUILD)('the full build: the Only hidden chip turns hidden=1 on and off', async () => {
    const fixture = await render([fullItem]);
    const el = fixture.nativeElement as HTMLElement;
    expect(chip(el)?.textContent?.trim()).toBe('Only hidden');
    expect(chip(el)?.getAttribute('aria-pressed')).toBe('false');
    chip(el)!.click();
    expect(fixture.componentInstance.changes).toEqual([{ hidden: '1' }]);
    fixture.componentInstance.params.set({ hidden: '1' });
    fixture.componentInstance.items.set([]); // nothing left: the chip stays while it is on
    await fixture.whenStable();
    expect(chip(el)?.getAttribute('aria-pressed')).toBe('true');
    chip(el)!.click();
    expect(fixture.componentInstance.changes).toEqual([{ hidden: '1' }, { hidden: null }]);
    fixture.componentInstance.params.set({});
    await fixture.whenStable();
    expect(chip(el)).not.toBeNull(); // full-shape answers were seen once
  });

  it.runIf(FULL_BUILD)('the full build owns hidden=1 in the URL, sends hidden=true and says "hidden"', () => {
    expect(listOptionParams(url({ hidden: '1', q: 'x' }))).toEqual({ hidden: '1' });
    expect(listOptionParams(url({ hidden: 'true' }))).toEqual({});
    expect(listOptionRequest({ hidden: '1' })).toEqual({ hidden: 'true' });
    expect(listOptionRequest({})).toEqual({});
    expect(listOptionWord({ hidden: '1' })).toBe('hidden');
    expect(listOptionWord({})).toBeNull();
  });
});
