import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FieldDef } from '../../models/field.model';
import { Suggestion } from '../../models/label.model';
import { QueryGroup } from '../../models/search.model';
import { FULL_FIELDS, NORMAL_FIELDS } from '../../testing/test-entries';
import { ACTOR } from '../../testing/test-fields';
import { QueryConditionComponent } from '../query-condition/query-condition.component';
import { By } from '@angular/platform-browser';
import { MatSelect } from '@angular/material/select';
import { newGroup, toFilter } from '../../utils/search-query';
import { LabelSearch, QueryGroupComponent } from './query-group.component';

@Component({
  imports: [QueryGroupComponent],
  template: `<app-query-group
    [(group)]="query"
    [fields]="fields()"
    [suggestions]="suggestions()"
    [pictureFields]="['actor']"
    (labelSearch)="searched.set($event)"
  />`,
})
class Host {
  readonly query = signal<QueryGroup>(newGroup('AND'));
  readonly fields = signal<FieldDef[]>(NORMAL_FIELDS.filter((f) => f.operators.length > 0));
  readonly suggestions = signal<Record<string, Suggestion[]>>({});
  readonly searched = signal<LabelSearch | null>(null);
}

describe('QueryGroupComponent', () => {
  let fixture: ComponentFixture<Host>;

  beforeEach(async () => {
    fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
  });

  const el = () => fixture.nativeElement as HTMLElement;
  const host = () => fixture.componentInstance;
  const json = () => toFilter(host().query(), new Map(host().fields().map((f) => [f.key, f])));

  async function click(selector: string, root: ParentNode = el()) {
    (root.querySelector(selector) as HTMLElement).click();
    await fixture.whenStable();
  }

  const conditionOf = (conditionIndex: number) => fixture.debugElement.queryAll(By.css('.query-condition'))[conditionIndex];

  /** The Material select of the n-th condition (document order) that matches `selector`, or null for an input. */
  function selectOf(conditionIndex: number, selector: string): MatSelect | null {
    const found = conditionOf(conditionIndex).query(By.css(selector));
    return found.componentInstance instanceof MatSelect ? found.componentInstance : null;
  }

  /** Picks options of a Material select (a multiple select gets each value) through its own API. */
  async function pick(conditionIndex: number, select: MatSelect, values: string[]) {
    select.open();
    fixture.detectChanges();
    for (const value of values) {
      select.options.find((o) => o.value === value)!.select();
    }
    select.close();
    fixture.detectChanges();
    await fixture.whenStable();
  }

  /** Sets the n-th condition's select (a Material select) or input (native, fires `event`). */
  async function set(conditionIndex: number, selector: string, value: string, event = 'change') {
    const select = selectOf(conditionIndex, selector);
    if (select) {
      await pick(conditionIndex, select, [value]);
      return;
    }
    const input = conditionOf(conditionIndex).query(By.css(selector)).nativeElement as HTMLInputElement;
    input.value = value;
    input.dispatchEvent(new Event(event));
    await fixture.whenStable();
  }

  /** The option values and labels of a condition's Material select. */
  function optionsOf(conditionIndex: number, selector: string): { value: string; label: string }[] {
    const select = selectOf(conditionIndex, selector)!;
    return select.options.map((o) => ({ value: o.value, label: o.viewValue }));
  }


  it('shows AND / OR only with two or more conditions or groups on its level', async () => {
    const toggle = () => el().querySelector('.query-group.root > .op-toggle');
    expect(toggle()).toBeNull();
    await click('.add-condition');
    expect(toggle()).toBeNull();
    await click('.add-condition');
    expect(toggle()).not.toBeNull();
    await click('.query-group.root > .op-toggle [data-value=OR]');
    await click('.query-group.root > .op-toggle [data-value=AND]');
    expect(host().query().op).toBe('AND');
  });

  it('builds a nested AND / OR tree from clicks and produces the request JSON', async () => {
    await click('.add-condition');
    await set(0, '.field-input', 'status');
    await set(0, '.value-input', 'WATCHED');
    await click('.add-group');
    // the new group combines with OR and already has an empty condition
    const nested = el().querySelector('.query-group.nested') as HTMLElement;
    expect(nested.getAttribute('data-depth')).toBe('2');
    await set(1, '.field-input', 'releaseDate');
    await set(1, '.op-input', 'GTE');
    await set(1, '.value-input', '2015-01-01', 'input');
    await click('.add-condition', nested);
    await set(2, '.field-input', 'title');
    await set(2, '.op-input', 'CONTAINS');
    await set(2, '.value-input', 'heat', 'input');

    expect(json()).toEqual({
      op: 'AND',
      children: [
        { field: 'status', cmp: 'EQ', value: 'WATCHED' },
        {
          op: 'OR',
          children: [
            { field: 'releaseDate', cmp: 'GTE', value: '2015-01-01' },
            { field: 'title', cmp: 'CONTAINS', value: 'heat' },
          ],
        },
      ],
    });

    expect(el().querySelector('.query-group.root > .op-toggle [data-value=AND]')!.textContent!.trim()).toBe('AND');
    expect(el().querySelector('.query-group.root > .op-toggle [data-value=OR]')!.textContent!.trim()).toBe('OR');
    // switch the root to OR, then remove the nested group
    await click('.query-group.root > .op-toggle [data-value=OR]');
    expect(host().query().op).toBe('OR');
    await click('.remove-group', nested);
    expect(json()).toEqual({ op: 'OR', children: [{ field: 'status', cmp: 'EQ', value: 'WATCHED' }] });
    await click('.remove-condition');
    expect(json()).toBeNull();
    expect(el().textContent).toContain('No conditions yet.');
  });

  it('the root group cannot be removed and nesting stops at the depth limit', async () => {
    expect(el().querySelector('.remove-group')).toBeNull();
    for (let depth = 1; depth <= 3; depth++) {
      const groups = el().querySelectorAll('.query-group');
      await click('.add-group', groups[groups.length - 1]);
    }
    // root + 3 nested groups = 4 levels; their conditions are level 5: with the library's AND root above, the backend's limit of 6
    const groups = el().querySelectorAll('.query-group');
    expect(groups.length).toBe(4);
    expect(groups[3].querySelector(':scope > .group-actions .add-group')).toBeNull();
    expect(groups[2].querySelector(':scope > .group-actions .add-group')).not.toBeNull();
  });

  it('BETWEEN, IN and the field-state operators get the right value inputs', async () => {
    await click('.add-condition');
    await set(0, '.field-input', 'releaseDate');
    await set(0, '.op-input', 'BETWEEN');
    expect(el().querySelectorAll('.query-condition .value-input').length).toBe(2);
    expect((el().querySelector('.value-input') as HTMLInputElement).type).toBe('date');
    await set(0, '.op-input', 'IS_UNKNOWN');
    expect(el().querySelectorAll('.query-condition .value-input').length).toBe(0);
    expect(json()).toEqual({ op: 'AND', children: [{ field: 'releaseDate', cmp: 'IS_UNKNOWN' }] });
    await set(0, '.field-input', 'status');
    await set(0, '.op-input', 'IN');
    const multi = selectOf(0, '.value-input')!;
    expect(multi.multiple).toBe(true);
    await pick(0, multi, ['WANT_TO_WATCH', 'WATCHED']);
    expect(json()).toEqual({
      op: 'AND',
      children: [{ field: 'status', cmp: 'IN', value: ['WANT_TO_WATCH', 'WATCHED'] }],
    });
  });

  it('a tag condition asks for suggestions through an output and shows them', async () => {
    await click('.add-condition');
    await set(0, '.field-input', 'tag');
    expect(optionsOf(0, '.op-input').map((o) => o.label)).toEqual([
      'has',
      "doesn't have",
      'has any of',
      'has any',
      'has none',
    ]);
    await set(0, '.value-input', 'cri', 'input');
    await new Promise((r) => setTimeout(r, 200));
    expect(host().searched()).toEqual({ field: 'tag', q: 'cri' });
    expect(json()).toEqual({ op: 'AND', children: [{ field: 'tag', cmp: 'EQ', value: 'cri' }] });
  });

  it('normal mode never offers the hidden field; full mode does', async () => {
    await click('.add-condition');
    const options = () => optionsOf(0, '.field-input').map((o) => o.value);
    expect(options()).not.toContain('hidden');
    expect(el().textContent).not.toMatch(/hidden/i);
    host().fields.set(FULL_FIELDS.filter((f) => f.operators.length > 0));
    await fixture.whenStable();
    expect(options()).toContain('hidden');
    await set(0, '.field-input', 'hidden');
    await set(0, '.value-input', 'true');
    expect(json()).toEqual({ op: 'AND', children: [{ field: 'hidden', cmp: 'EQ', value: true }] });
  });

  it('passes the picture on request (review R55b) to the conditions of the picture fields, also in nested groups', async () => {
    host().fields.set([...NORMAL_FIELDS.filter((f) => f.operators.length > 0), ACTOR]);
    await click('.add-condition');
    await set(0, '.field-input', 'actor');
    await click('.add-group');
    await set(1, '.field-input', 'actor');
    await click('.add-condition');
    await set(2, '.field-input', 'tag');
    const pictures = () =>
      fixture.debugElement
        .queryAll(By.directive(QueryConditionComponent))
        .map((d) => [(d.componentInstance as QueryConditionComponent).condition().field, d.componentInstance.pictures()]);
    expect(pictures()).toEqual([
      ['actor', true],
      ['actor', true],
      ['tag', false],
    ]);
  });
});
