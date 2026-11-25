import { TestKey } from '@angular/cdk/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MatAutocompleteHarness } from '@angular/material/autocomplete/testing';
import { MatSelectHarness } from '@angular/material/select/testing';
import { FieldDef } from '../../models/field.model';
import { Suggestion } from '../../models/label.model';
import { QueryCondition } from '../../models/search.model';
import { NORMAL_FIELDS } from '../../testing/test-entries';
import { ACTOR, COMPOSER, DIRECTOR, RELEASE_DATE, TAGS, TITLE } from '../../testing/test-fields';
import { newCondition } from '../../utils/search-query';
import { QueryConditionComponent } from './query-condition.component';

@Component({
  imports: [QueryConditionComponent],
  template: `<app-query-condition
    [(condition)]="condition"
    [fields]="fields"
    [suggestions]="suggestions()"
    [pictures]="pictures()"
    (remove)="removed.set(true)"
  />`,
})
class Host {
  readonly condition = signal<QueryCondition>(newCondition());
  readonly fields: FieldDef[] = [...NORMAL_FIELDS.filter((f) => f.operators.length > 0), ACTOR, COMPOSER, DIRECTOR];
  readonly suggestions = signal<Suggestion[]>([]);
  readonly pictures = signal(false);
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
    const field = await TestbedHarnessEnvironment.loader(fixture).getHarness(MatSelectHarness.with({ selector: '.field-input' }));
    await field.open();
    const labels = (await field.getOptions()).length ? await Promise.all((await field.getOptions()).map((o) => o.getText())) : [];
    await field.close();
    expect(labels).toContain('Runtime (movies)');
    expect(labels).toContain('Last watched (movies)');
    component().setField('runtimeMinutes');
    await fixture.whenStable();
    expect((el().querySelector('.value-input') as HTMLInputElement).type).toBe('number');
    expect(el().textContent).toContain('min');
  });

  describe('picture on request in the actor suggestions (review R55b)', () => {
    const actors: Suggestion[] = [
      { id: 'p1', name: 'Peter Sellers', pictureUrl: 'https://example.org/sellers.jpg' },
      { id: 'p2', name: 'Peter Nobody' },
    ];
    let auto: MatAutocompleteHarness;

    async function openList(field: FieldDef, pictures: boolean, cmp: 'EQ' | 'IN' = 'EQ') {
      host().condition.set(newCondition(field, cmp));
      host().suggestions.set(actors);
      host().pictures.set(pictures);
      await fixture.whenStable();
      auto = await TestbedHarnessEnvironment.documentRootLoader(fixture).getHarness(MatAutocompleteHarness);
      await auto.focus();
      expect(await auto.isOpen()).toBe(true);
    }

    const panel = () => document.querySelector('.mat-mdc-autocomplete-panel') as HTMLElement;
    const row = (i: number) => panel().querySelectorAll('mat-option')[i] as HTMLElement;
    const iconOf = (i: number) => row(i).querySelector('button.suggestion-picture-button') as HTMLButtonElement | null;
    const images = () => [...panel().querySelectorAll('img')].map((img) => img.getAttribute('src'));

    for (const cmp of ['EQ', 'IN'] as const) {
      it(`"actor ${cmp}": both icon states; a click shows only that picture and picks no value`, async () => {
        await openList(ACTOR, true, cmp);
        expect(iconOf(0)).not.toBeNull();
        expect(iconOf(1)).toBeNull();
        expect(row(1).querySelector('.suggestion-no-picture')).not.toBeNull();
        expect(images()).toEqual([]);
        iconOf(0)!.click();
        await fixture.whenStable();
        expect(images()).toEqual(['https://example.org/sellers.jpg']);
        expect(host().condition().values.filter((v) => v)).toEqual([]);
        expect(await auto.isOpen()).toBe(true);
        await (await auto.host()).sendKeys(TestKey.ESCAPE);
        expect(images()).toEqual([]);
        expect(await auto.isOpen()).toBe(true);
      });
    }

    it('tag and genre suggestions have no picture icon', async () => {
      await openList(TAGS, false);
      expect(row(0).querySelector('app-suggestion-picture')).toBeNull();
    });

    it('a picture that does not load falls back to the stand-in graphic', async () => {
      await openList(ACTOR, true);
      iconOf(0)!.click();
      await fixture.whenStable();
      row(0).querySelector('img')!.dispatchEvent(new Event('error'));
      await fixture.whenStable();
      expect(images()).toEqual([]);
      expect(row(0).querySelector('.suggestion-thumbnail .stand-in')).not.toBeNull();
    });
  });
});

describe('QueryConditionComponent: the composer (step 15)', () => {
  let fixture: ComponentFixture<Host>;

  beforeEach(async () => {
    fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
  });

  const host = () => fixture.componentInstance;

  for (const cmp of ['EQ', 'IN'] as const) {
    it(`"composer ${cmp}" offers the composer suggestions and picking one sets the value`, async () => {
      host().condition.set(newCondition(COMPOSER, cmp));
      host().suggestions.set([{ id: 'c1', name: 'Howard Shore' }]);
      await fixture.whenStable();
      const auto = await TestbedHarnessEnvironment.documentRootLoader(fixture).getHarness(MatAutocompleteHarness);
      await auto.focus();
      expect(await auto.isOpen()).toBe(true);
      await auto.selectOption({ text: /Howard Shore/ });
      expect(host().condition().values).toEqual(['Howard Shore']);
    });
  }
});

describe('QueryConditionComponent: directors and creators (step 20)', () => {
  let fixture: ComponentFixture<Host>;

  beforeEach(async () => {
    fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
  });

  const host = () => fixture.componentInstance;

  it('"director includes any of" offers the filmmaker suggestions and picking one adds a value', async () => {
    host().condition.set(newCondition(DIRECTOR, 'IN'));
    host().suggestions.set([{ id: 'f1', name: 'Lana Wachowski' }]);
    await fixture.whenStable();
    const auto = await TestbedHarnessEnvironment.documentRootLoader(fixture).getHarness(MatAutocompleteHarness);
    await auto.focus();
    expect(await auto.isOpen()).toBe(true);
    await auto.selectOption({ text: /Lana Wachowski/ });
    expect(host().condition().values).toEqual(['Lana Wachowski']);
  });
});
