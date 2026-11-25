import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatSelect } from '@angular/material/select';
import { By } from '@angular/platform-browser';
import { FieldDef } from '../../models/field.model';
import { Suggestion } from '../../models/label.model';
import { QueryGroup, SavedSearch } from '../../models/search.model';
import { FULL_FIELDS, NORMAL_FIELDS } from '../../testing/test-entries';
import { ACTOR, RELEASE_DATE, STATUS, TAGS } from '../../testing/test-fields';
import { newCondition, newGroup } from '../../utils/search-query';
import { QueryConditionComponent } from '../query-condition/query-condition.component';
import { LabelSearch, QueryGroupComponent } from '../query-group/query-group.component';
import { AdvancedPanelComponent } from './advanced-panel.component';

@Component({
  imports: [AdvancedPanelComponent],
  template: `<app-advanced-panel
    [(query)]="query"
    [fields]="fields()"
    [saved]="saved()"
    [suggestions]="suggestions()"
    [errors]="errors()"
    (load)="loaded.push($event)"
    (remove)="removed.push($event)"
    (save)="savedNames.push($event)"
    (labelSearch)="searched.push($event)"
  />`,
})
class Host {
  readonly query = signal<QueryGroup>(newGroup('AND'));
  readonly fields = signal<FieldDef[]>(NORMAL_FIELDS.filter((f) => f.operators.length > 0));
  readonly saved = signal<SavedSearch[]>([]);
  readonly suggestions = signal<Record<string, Suggestion[]>>({});
  readonly errors = signal<Record<number, string>>({});
  readonly loaded: SavedSearch[] = [];
  readonly removed: SavedSearch[] = [];
  readonly savedNames: string[] = [];
  readonly searched: LabelSearch[] = [];
}

describe('AdvancedPanelComponent', () => {
  let fixture: ComponentFixture<Host>;
  const SAVED: SavedSearch = { id: 's1', name: 'Old dramas' };

  beforeEach(async () => {
    fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
  });

  const el = () => fixture.nativeElement as HTMLElement;
  const host = () => fixture.componentInstance;

  async function setQuery(group: QueryGroup) {
    host().query.set(group);
    await fixture.whenStable();
  }

  it('is the region the Advanced button controls, with the saved searches and the builder', () => {
    const section = el().querySelector('section.advanced-panel')!;
    expect(section.id).toBe('advanced-panel');
    expect(section.getAttribute('aria-label')).toBe('Advanced search');
    expect(section.querySelector('app-saved-searches')).not.toBeNull();
    expect(section.querySelector('.builder .query-group')).not.toBeNull();
  });

  it('the builder edits the query of the page (two-way)', async () => {
    (el().querySelector('.add-condition') as HTMLButtonElement).click();
    await fixture.whenStable();
    expect(host().query().children.length).toBe(1);
    await setQuery(newGroup('AND', [newCondition(STATUS, 'EQ', ['WATCHED']), newCondition(STATUS, 'EQ', ['WATCHED'])]));
    expect(el().querySelectorAll('.query-condition').length).toBe(2);
  });

  it('offers the fields it is given, so full mode also gets the hidden field', async () => {
    const options = () =>
      (fixture.debugElement.query(By.css('.field-input')).componentInstance as MatSelect).options.map((o) => o.value);
    await setQuery(newGroup('AND', [newCondition()]));
    expect(options()).not.toContain('hidden');
    host().fields.set(FULL_FIELDS.filter((f) => f.operators.length > 0));
    await fixture.whenStable();
    expect(options()).toContain('hidden');
  });

  it('counts the incomplete conditions, which are left out', async () => {
    expect(el().querySelector('.incomplete-count')).toBeNull();
    await setQuery(newGroup('AND', [newCondition(RELEASE_DATE, 'BETWEEN', ['2000-01-01', ''])]));
    expect(el().querySelector('.incomplete-count')?.textContent).toContain('1 condition is incomplete and left out.');
    await setQuery(newGroup('AND', [newCondition(), newCondition(STATUS, 'EQ', []), newCondition(STATUS, 'EQ', ['WATCHED'])]));
    expect(el().querySelector('.incomplete-count')?.textContent).toContain('2 conditions are incomplete and left out.');
    await setQuery(newGroup('AND', [newCondition(STATUS, 'EQ', ['WATCHED'])]));
    expect(el().querySelector('.incomplete-count')).toBeNull();
  });

  it('passes the saved searches on and emits load, remove and save', async () => {
    host().saved.set([SAVED]);
    await fixture.whenStable();
    (el().querySelector('.saved-load') as HTMLButtonElement).click();
    (el().querySelector('.saved-remove') as HTMLButtonElement).click();
    const name = el().querySelector('.saved-name') as HTMLInputElement;
    name.value = 'Watched';
    name.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    (el().querySelector('.saved-save') as HTMLButtonElement).click();
    expect(host().loaded).toEqual([SAVED]);
    expect(host().removed).toEqual([SAVED]);
    expect(host().savedNames).toEqual(['Watched']);
  });

  it('shows a condition error under its row', async () => {
    const date = newCondition(RELEASE_DATE, 'GTE', ['2015-01-01']);
    await setQuery(newGroup('AND', [date]));
    host().errors.set({ [date.id]: 'must be a date' });
    await fixture.whenStable();
    expect(el().querySelector(`.query-condition[data-id="${date.id}"] .condition-error`)?.textContent).toContain(
      'must be a date',
    );
  });

  it('emits the typed label text and passes the suggestions down; actor suggestions have pictures', async () => {
    const tag = newCondition(TAGS, 'IN', []);
    const actor = newCondition(ACTOR, 'IN', []);
    await setQuery(newGroup('AND', [tag, actor]));
    const group = fixture.debugElement.query(By.directive(QueryGroupComponent)).componentInstance as QueryGroupComponent;
    group.labelSearch.emit({ field: 'tag', q: 'cri' });
    expect(host().searched).toEqual([{ field: 'tag', q: 'cri' }]);
    host().suggestions.set({ tag: [{ id: 't1', name: 'crime' }] });
    await fixture.whenStable();
    const conditions = fixture.debugElement
      .queryAll(By.directive(QueryConditionComponent))
      .map((d) => d.componentInstance as QueryConditionComponent);
    expect(conditions[0].suggestions()).toEqual([{ id: 't1', name: 'crime' }]);
    expect(conditions[0].pictures()).toBe(false);
    expect(conditions[1].pictures()).toBe(true);
  });
});
