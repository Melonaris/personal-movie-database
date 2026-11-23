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
    const toggle = el().querySelector('.hidden-filter [role=switch]') as HTMLButtonElement;
    expect(el().textContent).toContain('Only hidden');
    toggle.click();
    await fixture.whenStable();
    toggle.click();
    expect(changes).toEqual([[{ field: 'hidden', cmp: 'EQ', value: true }], []]);
  });

  it.runIf(FULL_BUILD)("full mode: the filter is the app's own switch, named by its visible text (review R99)", async () => {
    await render(FULL_FIELDS);
    const toggle = el().querySelector('app-toggle-switch.hidden-filter [role=switch]') as HTMLButtonElement;
    expect(el().querySelector('mat-slide-toggle')).toBeNull();
    expect(toggle.getAttribute('aria-label')).toBe('Only hidden');
    expect(toggle.textContent?.trim()).toBe('Only hidden');
    expect(toggle.getAttribute('aria-checked')).toBe('false');
    toggle.click();
    await fixture.whenStable();
    expect(toggle.getAttribute('aria-checked')).toBe('true');
  });
});
