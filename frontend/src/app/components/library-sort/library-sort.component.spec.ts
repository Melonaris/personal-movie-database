import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { MatSelect } from '@angular/material/select';
import { FieldDef } from '../../models/field.model';
import { RELEASE_DATE, RUNTIME, TITLE } from '../../testing/test-fields';
import { LibrarySortComponent } from './library-sort.component';

@Component({
  imports: [LibrarySortComponent],
  template: `<app-library-sort [sortKey]="sortKey()" [fields]="fields()" (changed)="picked.push($event)" />`,
})
class Host {
  readonly sortKey = signal('title');
  readonly fields = signal<FieldDef[]>([TITLE, RELEASE_DATE, RUNTIME]);
  readonly picked: string[] = [];
}

describe('LibrarySortComponent', () => {
  let fixture: ComponentFixture<Host>;

  beforeEach(async () => {
    fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
  });

  afterEach(() => {
    document.querySelectorAll('.cdk-overlay-container').forEach((c) => (c.innerHTML = ''));
  });

  const el = () => fixture.nativeElement as HTMLElement;
  const host = () => fixture.componentInstance;
  const sort = () => fixture.debugElement.query(By.directive(LibrarySortComponent)).componentInstance as LibrarySortComponent;
  const select = () => fixture.debugElement.query(By.directive(MatSelect)).componentInstance as MatSelect;

  async function sortKey(key: string) {
    host().sortKey.set(key);
    await fixture.whenStable();
  }

  it('offers the presets, then the sortable fields under "By field"', async () => {
    (el().querySelector('.sort-select') as HTMLElement).click();
    await fixture.whenStable();
    const options = [...document.querySelectorAll('mat-option')].map((o) => o.textContent?.trim());
    expect(options).toEqual([
      'Title (A–Z)',
      'Recently added',
      'Recently changed',
      'Release date (newest first)',
      'Recently started',
      'Score (best first)',
      'Title',
      'Release date',
      'Runtime (movies)',
    ]);
    expect(document.querySelector('mat-optgroup')?.textContent).toContain('By field');
  });

  it('has no "By field" group without sortable fields', async () => {
    host().fields.set([]);
    await fixture.whenStable();
    (el().querySelector('.sort-select') as HTMLElement).click();
    await fixture.whenStable();
    expect(document.querySelector('mat-optgroup')).toBeNull();
    expect(document.querySelectorAll('mat-option').length).toBe(6);
  });

  it('a preset is emitted as its key and shows no direction toggle', async () => {
    sort().setSortChoice('added');
    expect(host().picked).toEqual(['added']);
    await sortKey('added');
    expect(select().value).toBe('added');
    expect(el().querySelector('.sort-dir')).toBeNull();
  });

  it('a field starts ascending; another field keeps the direction', async () => {
    sort().setSortChoice('field:releaseDate');
    expect(host().picked).toEqual(['releaseDate.asc']);
    await sortKey('releaseDate.desc');
    expect(select().value).toBe('field:releaseDate');
    sort().setSortChoice('field:title');
    expect(host().picked).toEqual(['releaseDate.asc', 'title.desc']);
  });

  it('the direction toggle shows the direction of a field sort and flips it', async () => {
    await sortKey('releaseDate.asc');
    const toggle = el().querySelector('.sort-dir')!;
    expect(toggle.querySelector('[role=radiogroup]')!.getAttribute('aria-label')).toBe('Sort direction');
    expect(toggle.querySelector('[aria-checked=true]')?.textContent?.trim()).toBe('Ascending');
    (toggle.querySelector('[data-value=DESC]') as HTMLButtonElement).click();
    expect(host().picked).toEqual(['releaseDate.desc']);
  });

  it('a direction without a field sort emits nothing', () => {
    sort().setSortDir('DESC');
    expect(host().picked).toEqual([]);
  });
});
