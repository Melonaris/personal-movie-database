import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FieldDef } from '../../models/field.model';
import { QueryCondition } from '../../models/search.model';
import { NORMAL_FIELDS } from '../../testing/test-entries';
import { RELEASE_DATE, TITLE } from '../../testing/test-fields';
import { newCondition } from '../../utils/search-query';
import { QueryConditionComponent } from './query-condition.component';

@Component({
  imports: [QueryConditionComponent],
  template: `<app-query-condition [(condition)]="condition" [fields]="fields" (remove)="removed.set(true)" />`,
})
class Host {
  readonly condition = signal<QueryCondition>(newCondition());
  readonly fields: FieldDef[] = NORMAL_FIELDS.filter((f) => f.operators.length > 0);
  readonly removed = signal(false);
}

describe('QueryConditionComponent', () => {
  let fixture: ComponentFixture<Host>;

  beforeEach(async () => {
    fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
  });

  const el = () => fixture.nativeElement as HTMLElement;
  const host = () => fixture.componentInstance;
  const component = () => fixture.debugElement.children[0].componentInstance as QueryConditionComponent;

  it('a new field starts with its first operator and no values; changing the operator keeps what fits', async () => {
    host().condition.set(newCondition(RELEASE_DATE, 'GTE', ['2015-01-01']));
    await fixture.whenStable();
    component().setOperator('BETWEEN');
    expect(host().condition().values).toEqual(['2015-01-01', '']);
    component().setOperator('LT');
    expect(host().condition().values).toEqual(['2015-01-01']);
    component().setField('title');
    expect(host().condition()).toMatchObject({ field: 'title', cmp: 'EQ', values: [] });
  });

  it('IN on a text field collects values as chips', async () => {
    host().condition.set(newCondition(TITLE, 'IN'));
    await fixture.whenStable();
    component().addValue(' Heat ');
    component().addValue('Ronin');
    component().addValue('Heat');
    await fixture.whenStable();
    expect(host().condition().values).toEqual(['Heat', 'Ronin']);
    expect(el().querySelectorAll('mat-chip-row').length).toBe(2);
    component().removeValue(0);
    expect(host().condition().values).toEqual(['Ronin']);
  });

  it('shows a hint while incomplete and emits remove', async () => {
    host().condition.set(newCondition(TITLE, 'CONTAINS'));
    await fixture.whenStable();
    expect(el().querySelector('.incomplete-hint')).not.toBeNull();
    component().setValue(0, 'heat');
    await fixture.whenStable();
    expect(el().querySelector('.incomplete-hint')).toBeNull();
    (el().querySelector('.remove-condition') as HTMLElement).click();
    expect(host().removed()).toBe(true);
  });

  it('labels fields that only apply to one type and uses a minutes suffix for durations', async () => {
    const labels = [...el().querySelectorAll('.field-input option')].map((o) => o.textContent?.trim());
    expect(labels).toContain('Runtime (movies)');
    expect(labels).toContain('Last watched (movies)');
    component().setField('runtimeMinutes');
    await fixture.whenStable();
    expect((el().querySelector('.value-input') as HTMLInputElement).type).toBe('number');
    expect(el().textContent).toContain('min');
  });
});
