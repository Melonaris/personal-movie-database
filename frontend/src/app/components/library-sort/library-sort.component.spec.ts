import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { MatSelect } from '@angular/material/select';
import { EntryType, FieldDef } from '../../models/field.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { COMPOSER, RELEASE_DATE, RUNTIME, STATUS, TITLE } from '../../testing/test-fields';
import { LibrarySortComponent } from './library-sort.component';

@Component({
  imports: [LibrarySortComponent],
  template: `<app-library-sort
    [sortKey]="sortKey()"
    [fields]="fields()"
    [type]="type()"
    (changed)="picked.push($event)"
  />`,
})
class Host {
  readonly sortKey = signal('title.asc');
  readonly type = signal<EntryType | null>(null);
  readonly fields = signal<FieldDef[]>(NORMAL);
  readonly picked: string[] = [];
}

const TYPE: FieldDef = { ...TITLE, key: 'type', label: 'Type' };
/** The sortable fields of the session (Hidden only in the full build); the order of /api/fields doesn't matter. */
const HIDDEN_OPTION = FULL_BUILD ? ['Field: Hidden'] : [];
const HIDDEN: FieldDef = { ...TITLE, key: 'hidden', label: 'Hidden' };
const NORMAL: FieldDef[] = [TITLE, TYPE, STATUS, RELEASE_DATE, RUNTIME, COMPOSER, ...(FULL_BUILD ? [HIDDEN] : [])].map((f) => ({
  ...f,
  sortable: true,
}));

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
  const select = () =>
    fixture.debugElement.query(By.directive(MatSelect)).componentInstance as MatSelect;
  const button = () => el().querySelector('.sort-dir') as HTMLButtonElement;

  async function set(name: 'sortKey' | 'type' | 'fields', value: unknown) {
    (host()[name] as { set(v: unknown): void }).set(value);
    await fixture.whenStable();
  }

  /** The option labels with their group, in order: `Recently added`, then `Field: Title` and so on. */
  async function options(): Promise<string[]> {
    (el().querySelector('.sort-select') as HTMLElement).click();
    await fixture.whenStable();
    const labels: string[] = [];
    document.querySelectorAll('mat-option').forEach((o) => {
      const group = o.closest('mat-optgroup') ? 'Field: ' : '';
      labels.push(group + o.textContent?.trim());
    });
    return labels;
  }

  it('offers the "Recently ..." options, then the "Field" group, for All', async () => {
    expect(await options()).toEqual([
      'Recently added',
      'Recently changed',
      'Recently started',
      'Field: Title',
      'Field: Type',
      'Field: Status',
      'Field: Release date',
      'Field: Score',
      ...HIDDEN_OPTION,
      'Field: Composer',
    ]);
    expect(document.querySelector('mat-optgroup')?.textContent).toContain('Field');
  });

  it('Movies: no Recently started and no Type, but Runtime', async () => {
    await set('type', 'MOVIE');
    expect(await options()).toEqual([
      'Recently added',
      'Recently changed',
      'Field: Title',
      'Field: Status',
      'Field: Release date',
      'Field: Runtime',
      'Field: Score',
      ...HIDDEN_OPTION,
      'Field: Composer',
    ]);
  });

  it('Series: Recently started, no Type and no Runtime', async () => {
    await set('type', 'SERIES');
    expect(await options()).toEqual([
      'Recently added',
      'Recently changed',
      'Recently started',
      'Field: Title',
      'Field: Status',
      'Field: Release date',
      'Field: Score',
      ...HIDDEN_OPTION,
      'Field: Composer',
    ]);
  });

  it('has the Hidden option (between Score and Composer) in the full build only', async () => {
    expect((await options()).includes('Field: Hidden')).toBe(FULL_BUILD);
  });

  it('keeps Score and leaves out fields the session cannot sort by', async () => {
    await set('fields', [TITLE]);
    expect(await options()).toEqual([
      'Recently added',
      'Recently changed',
      'Recently started',
      'Field: Title',
      'Field: Score',
    ]);
  });

  it('shows the sort in effect as the select value', async () => {
    await set('sortKey', 'createdAt.asc');
    expect(select().value).toBe('createdAt');
    await set('sortKey', 'releaseDate.desc');
    expect(select().value).toBe('releaseDate');
  });

  it('a picked option starts in its own direction', () => {
    const sort = fixture.debugElement.query(By.directive(LibrarySortComponent))
      .componentInstance as LibrarySortComponent;
    for (const field of ['createdAt', 'releaseDate', 'score', 'title', 'runtimeMinutes']) {
      sort.setSortField(field);
    }
    expect(host().picked).toEqual([
      'createdAt.desc',
      'releaseDate.desc',
      'score.desc',
      'title.asc',
      'runtimeMinutes.asc',
    ]);
  });

  it('the direction button is there for every sort, "Recently ..." included, and flips it', async () => {
    for (const [key, flipped] of [
      ['title.asc', 'title.desc'],
      ['releaseDate.desc', 'releaseDate.asc'],
      ['createdAt.desc', 'createdAt.asc'],
      ['watchStarted.asc', 'watchStarted.desc'],
    ]) {
      await set('sortKey', key);
      button().click();
      expect(host().picked.at(-1)).toBe(flipped);
    }
  });

  it('the button says the direction and what a click does, and its arrow turns for ascending', async () => {
    await set('sortKey', 'title.desc');
    expect(button().getAttribute('aria-label')).toBe(
      'Sort direction: descending. Switch to ascending',
    );
    expect(button().classList).not.toContain('asc');
    await set('sortKey', 'title.asc');
    expect(button().getAttribute('aria-label')).toBe(
      'Sort direction: ascending. Switch to descending',
    );
    expect(button().classList).toContain('asc');
    expect(button().querySelector('mat-icon')?.textContent?.trim()).toBe('arrow_downward');
  });

  it('a former preset key shows as its field sort', async () => {
    await set('sortKey', 'added');
    expect(select().value).toBe('createdAt');
    button().click();
    expect(host().picked).toEqual(['createdAt.asc']);
  });
});
