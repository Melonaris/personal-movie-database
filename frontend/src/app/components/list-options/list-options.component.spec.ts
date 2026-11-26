import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FieldDef } from '../../models/field.model';
import { FilterCondition } from '../../models/search.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { FULL_FIELDS, NORMAL_FIELDS } from '../../testing/test-entries';
import { ListOptionsComponent } from './list-options.component';

describe('ListOptionsComponent', () => {
  let fixture: ComponentFixture<ListOptionsComponent>;
  let changes: FilterCondition[][];

  async function render(fields: FieldDef[]) {
    fixture = TestBed.createComponent(ListOptionsComponent);
    fixture.componentRef.setInput('fields', fields);
    changes = [];
    fixture.componentInstance.changed.subscribe((c) => changes.push(c));
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;

  it('normal mode: renders nothing', async () => {
    await render(NORMAL_FIELDS);
    expect(el().children.length).toBe(0);
  });

  it.runIf(!FULL_BUILD)('the normal build renders nothing, even for the full-mode field list', async () => {
    await render(FULL_FIELDS);
    expect(el().innerHTML).toBe('');
  });

  it.runIf(FULL_BUILD)('full mode: the "Only hidden" filter emits the search condition, and none when off', async () => {
    await render(FULL_FIELDS);
    const chip = el().querySelector('button.hidden-filter') as HTMLButtonElement;
    expect(el().textContent).toContain('Only hidden');
    chip.click();
    await fixture.whenStable();
    chip.click();
    expect(changes).toEqual([[{ field: 'hidden', cmp: 'EQ', value: true }], []]);
  });

  it.runIf(FULL_BUILD)('full mode: the filter is a toggle button like the Actors and Genres pages', async () => {
    await render(FULL_FIELDS);
    const chip = el().querySelector('button.pmdb-chip.hidden-filter') as HTMLButtonElement;
    expect(el().querySelector('app-toggle-switch, [role=switch]')).toBeNull();
    expect(chip.textContent?.trim()).toBe('Only hidden');
    expect(chip.getAttribute('aria-pressed')).toBe('false');
    chip.click();
    await fixture.whenStable();
    expect(chip.getAttribute('aria-pressed')).toBe('true');
  });
});
