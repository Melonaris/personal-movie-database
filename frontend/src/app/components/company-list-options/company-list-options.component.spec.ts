import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FULL_BUILD } from '../../testing/build-variant';
import { filterListOptions, listOptionParams } from '../../utils/company-list-options';
import { CompanyListOptionsComponent } from './company-list-options.component';

@Component({
  imports: [CompanyListOptionsComponent],
  template: `<app-company-list-options [params]="params()" (changed)="changes.push($event)" />`,
})
class Host {
  readonly params = signal<Record<string, string>>({});
  readonly changes: Record<string, string | null>[] = [];
}

const url = (values: Record<string, string>) => ({ get: (name: string) => values[name] ?? null });
const visible = { label: { id: '1', name: 'A24' }, entryCount: 2 };
const hidden = { label: { id: '2', name: 'Secret', hidden: true }, entryCount: 3 };

describe('CompanyListOptionsComponent', () => {
  it.runIf(!FULL_BUILD)('the normal build renders nothing, reads no option and leaves every item in view', async () => {
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.params.set({ hidden: '1' });
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).querySelector('app-company-list-options')?.innerHTML).toBe('');
    expect(listOptionParams(url({ hidden: '1' }))).toEqual({});
    expect(filterListOptions([visible, hidden] as never[], { hidden: '1' })).toHaveLength(2);
  });

  it.runIf(FULL_BUILD)('the full build: the Only hidden chip sets and clears hidden=1 and keeps only hidden ones', async () => {
    const fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    const chip = el.querySelector('app-company-list-options button') as HTMLButtonElement;
    expect(chip.textContent?.trim()).toBe('Only hidden');
    expect(chip.getAttribute('aria-pressed')).toBe('false');
    chip.click();
    expect(fixture.componentInstance.changes).toEqual([{ hidden: '1' }]);

    expect(listOptionParams(url({ hidden: '1' }))).toEqual({ hidden: '1' });
    expect(filterListOptions([visible, hidden] as never[], { hidden: '1' })).toEqual([hidden]);
    expect(filterListOptions([visible, hidden] as never[], {})).toHaveLength(2);
  });
});
