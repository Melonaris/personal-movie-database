import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { Collection } from '../../models/collection.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { CollectionsPage, SEARCH_DELAY_MS } from './collections.page';

const LIST = '/api/collections';

function col(id: string, name: string, memberCount = 2, parentIds: string[] = [], extra: Record<string, unknown> = {}): Collection {
  return {
    id,
    name,
    parentIds,
    topLevel: parentIds.length === 0,
    memberCount,
    childCount: 0,
    entryCount: memberCount,
    ...extra,
  };
}

describe('CollectionsPage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'collections', component: CollectionsPage }]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
    document.querySelectorAll('.cdk-overlay-container').forEach((c) => (c.innerHTML = ''));
    http.verify();
  });

  const el = () => harness.routeNativeElement as HTMLElement;
  const url = () => TestBed.inject(Router).url;
  const cards = () => [...el().querySelectorAll('.collection')] as HTMLElement[];
  const names = () => cards().map((c) => c.querySelector('.name')?.textContent?.trim());
  const count = () => el().querySelector('.page-count[role=status]')?.textContent?.trim();
  const empty = () => el().querySelector('.empty')?.textContent?.trim();
  const input = () => el().querySelector('.search-input') as HTMLInputElement;
  const selectText = (cls: string) => el().querySelector(`.${cls} .mat-mdc-select-value-text`)?.textContent?.trim();
  const pick = async (cls: string, label: string) => {
    (el().querySelector(`.${cls}`) as HTMLElement).click();
    await harness.fixture.whenStable();
    [...document.querySelectorAll<HTMLElement>('mat-option')].find((o) => o.textContent?.trim() === label)!.click();
    await harness.fixture.whenStable();
  };
  const menuItems = () => [...document.querySelectorAll('.collection-menu button[mat-menu-item]')] as HTMLButtonElement[];
  const menuItem = (label: string) => menuItems().find((b) => b.textContent?.trim() === label)!;
  const dialog = () => document.querySelector('.cdk-overlay-container [role=dialog]') as HTMLElement | null;
  const snack = () => document.querySelector('.mat-mdc-simple-snack-bar .mat-mdc-snack-bar-label')?.textContent?.trim();

  /** Opens the page at `to` and answers its one load. */
  async function render(body: Collection[] = [], to = '/collections'): Promise<void> {
    harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(to);
    await harness.fixture.whenStable();
    http.expectOne(LIST).flush(body);
    await harness.fixture.whenStable();
  }

  async function openMenu(index = 0): Promise<void> {
    (el().querySelectorAll('.more')[index] as HTMLButtonElement).click();
    await harness.fixture.whenStable();
  }

  function type(text: string) {
    input().value = text;
    input().dispatchEvent(new Event('input'));
  }

  const marvel = col('m', 'Marvel', 4);
  const phase1 = col('p1', 'Phase 1', 9, ['m']);
  const comfort = col('c', 'Comfort watches', 9);

  it('loads the list once and shows it by name as cards with the parents line, the members and the count', async () => {
    await render([comfort, phase1, marvel]);
    expect(names()).toEqual(['Comfort watches', 'Marvel', 'Phase 1']);
    expect(el().querySelector('h2')?.textContent?.trim()).toBe('Collections');
    expect(count()).toBe('3 collections');
    expect(cards()[1].querySelector('.parents')?.textContent?.trim()).toBe('Top level');
    expect(cards()[2].querySelector('.parents')?.textContent?.trim()).toBe('in Marvel');
    expect(cards()[1].querySelector('.count')?.textContent?.trim()).toBe('4 members');
    expect(selectText('show-select')).toBe('All');
    expect(selectText('sort-select')).toBe('By name');
    expect((cards()[1].querySelector('.collection-link') as HTMLAnchorElement).getAttribute('href')).toBe('/collections/m');
  });

  it('Show: Top level leaves the collections with a parent, in the URL as show=top, without a new request', async () => {
    await render([comfort, phase1, marvel]);
    await pick('show-select', 'Top level');
    expect(url()).toBe('/collections?show=top');
    expect(names()).toEqual(['Comfort watches', 'Marvel']);
    expect(count()).toBe('2 collections');
    await pick('show-select', 'All');
    expect(url()).toBe('/collections');
    expect(names().length).toBe(3);
  });

  it('sorts by members, most first, with the name as the tie-break', async () => {
    await render([marvel, phase1, comfort]);
    await pick('sort-select', 'Most members');
    expect(url()).toBe('/collections?sort=members');
    expect(names()).toEqual(['Comfort watches', 'Phase 1', 'Marvel']);
  });

  it('opens with the state of the URL', async () => {
    await render([comfort, phase1, marvel], '/collections?q=a&show=top&sort=members');
    expect(input().value).toBe('a');
    expect(selectText('show-select')).toBe('Top level');
    expect(selectText('sort-select')).toBe('Most members');
    expect(names()).toEqual(['Comfort watches', 'Marvel']);
    expect(count()).toBe('2 matches');
  });

  it('filters by name in the browser after the debounce and says what matches', async () => {
    await render([comfort, phase1, marvel]);
    vi.useFakeTimers();
    type('mar');
    vi.advanceTimersByTime(SEARCH_DELAY_MS - 1);
    expect(url()).toBe('/collections');
    vi.advanceTimersByTime(1);
    vi.useRealTimers();
    await harness.fixture.whenStable();
    http.expectNone(LIST);
    expect(url()).toBe('/collections?q=mar');
    expect(names()).toEqual(['Marvel']);
    expect(count()).toBe('1 match');
    (el().querySelector('.clear-search') as HTMLButtonElement).click();
    await harness.fixture.whenStable();
    expect(url()).toBe('/collections');
    expect(names().length).toBe(3);
  });

  it('says what an empty list or a search without a match means', async () => {
    await render([], '/collections');
    expect(empty()).toContain('No collections yet.');
    expect(count()).toBe('0 collections');
  });

  it('says No collection matches when the search finds none', async () => {
    await render([marvel], '/collections?q=zzz');
    expect(empty()).toBe('No collection matches "zzz".');
  });

  it('shows an error when the list cannot be loaded', async () => {
    harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/collections');
    await harness.fixture.whenStable();
    http.expectOne(LIST).flush({ message: 'boom' }, { status: 500, statusText: 'Server Error' });
    await harness.fixture.whenStable();
    expect(el().querySelector('.error[role=alert]')).not.toBeNull();
  });

  it('the card menu offers Edit, Add to collection and Delete, and no Hide or Show', async () => {
    await render([marvel]);
    await openMenu();
    expect(menuItems().map((b) => b.textContent?.trim())).toEqual(['Edit…', 'Add to collection…', 'Delete…']);
  });

  it('Delete asks first (what stays, that it cannot be undone), deletes, loads the list again and says so', async () => {
    const big = col('m', 'Marvel', 10, [], { childCount: 4, entryCount: 6 });
    await render([big, comfort]);
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false);
    await openMenu(1);
    menuItem('Delete…').click();
    await harness.fixture.whenStable();
    expect(confirm).toHaveBeenCalledWith(
      expect.stringContaining('Delete the collection "Marvel"? Its 4 sub-collections and 6 entries stay'),
    );
    expect(confirm.mock.calls[0][0]).toContain("This can't be undone.");
    http.expectNone((r) => r.method === 'DELETE');
    confirm.mockReturnValue(true);
    await openMenu(1);
    menuItem('Delete…').click();
    http.expectOne((r) => r.method === 'DELETE' && r.url === `${LIST}/m`).flush(null, { status: 204, statusText: 'No Content' });
    await harness.fixture.whenStable();
    http.expectOne(LIST).flush([comfort]);
    await harness.fixture.whenStable();
    expect(names()).toEqual(['Comfort watches']);
    expect(snack()).toBe('Deleted "Marvel".');
  });

  it('Edit saves only the changed fields, then loads the list again', async () => {
    await render([marvel]);
    await openMenu();
    menuItem('Edit…').click();
    await harness.fixture.whenStable();
    expect(dialog()).not.toBeNull();
    const name = dialog()!.querySelector('input[name=name]') as HTMLInputElement;
    expect(name.value).toBe('Marvel');
    name.value = 'Marvel Studios';
    name.dispatchEvent(new Event('input'));
    (dialog()!.querySelector('.submit') as HTMLButtonElement).click();
    const save = http.expectOne(`${LIST}/m`);
    expect(save.request.method).toBe('PATCH');
    expect(save.request.body).toEqual({ name: 'Marvel Studios' });
    save.flush({ ...marvel, name: 'Marvel Studios' });
    await harness.fixture.whenStable();
    http.expectOne(LIST).flush([{ ...marvel, name: 'Marvel Studios' }]);
    await harness.fixture.whenStable();
    expect(dialog()).toBeNull();
    expect(names()).toEqual(['Marvel Studios']);
  });

  it('Edit keeps the dialog open and shows the server error when saving fails', async () => {
    await render([marvel]);
    await openMenu();
    menuItem('Edit…').click();
    await harness.fixture.whenStable();
    const name = dialog()!.querySelector('input[name=name]') as HTMLInputElement;
    name.value = 'x';
    name.dispatchEvent(new Event('input'));
    (dialog()!.querySelector('.submit') as HTMLButtonElement).click();
    http.expectOne(`${LIST}/m`).flush({ errors: { name: 'is too long' } }, { status: 400, statusText: 'Bad Request' });
    await harness.fixture.whenStable();
    expect(dialog()).not.toBeNull();
    expect(dialog()!.textContent).toContain('is too long');
  });

  it('Add to collection puts this one into the picked collection, with Undo, and loads the list again', async () => {
    await render([comfort, marvel]);
    await openMenu(1);
    menuItem('Add to collection…').click();
    await harness.fixture.whenStable();
    const field = dialog()!.querySelector('input') as HTMLInputElement;
    field.value = 'comf';
    field.dispatchEvent(new Event('input'));
    await harness.fixture.whenStable();
    (dialog()!.querySelector('[role=option]') as HTMLElement).click();
    await harness.fixture.whenStable();
    const put = http.expectOne(`${LIST}/c/children/m`);
    expect(put.request.method).toBe('PUT');
    put.flush(null, { status: 204, statusText: 'No Content' });
    await harness.fixture.whenStable();
    http.expectOne(LIST).flush([comfort, { ...marvel, parentIds: ['c'], topLevel: false }]);
    await harness.fixture.whenStable();
    expect(snack()).toBe('Added "Marvel" to Comfort watches.');
    expect(cards()[1].querySelector('.parents')?.textContent?.trim()).toBe('in Comfort watches');
    (document.querySelector('.mat-mdc-snack-bar-action') as HTMLButtonElement).click();
    const undo = http.expectOne(`${LIST}/c/children/m`);
    expect(undo.request.method).toBe('DELETE');
    undo.flush(null, { status: 204, statusText: 'No Content' });
    await harness.fixture.whenStable();
    http.expectOne(LIST).flush([comfort, marvel]);
  });

  it('Add to collection does not offer the collection itself, its sub-collections or its parents', async () => {
    await render([marvel, phase1, comfort]);
    await openMenu(2); // Phase 1: in Marvel
    menuItem('Add to collection…').click();
    await harness.fixture.whenStable();
    const field = dialog()!.querySelector('input') as HTMLInputElement;
    field.value = 'a';
    field.dispatchEvent(new Event('input'));
    await harness.fixture.whenStable();
    const offered = [...dialog()!.querySelectorAll('[role=option]')].map((o) => o.getAttribute('aria-label') ?? o.textContent);
    expect(offered.join('|')).toContain('Comfort watches');
    expect(offered.join('|')).not.toContain('Phase 1');
    expect(offered.join('|')).not.toMatch(/Marvel(?! )/);
  });

  it('Add to collection can start a new collection with this one as its first member', async () => {
    await render([marvel]);
    await openMenu();
    menuItem('Add to collection…').click();
    await harness.fixture.whenStable();
    const field = dialog()!.querySelector('input') as HTMLInputElement;
    field.value = 'Weekend';
    field.dispatchEvent(new Event('input'));
    await harness.fixture.whenStable();
    (dialog()!.querySelector('[role=option]') as HTMLElement).click();
    await harness.fixture.whenStable();
    const post = http.expectOne(LIST);
    expect(post.request.method).toBe('POST');
    expect(post.request.body).toMatchObject({ name: 'Weekend', childIds: ['m'] });
    post.flush(col('w', 'Weekend', 4));
    await harness.fixture.whenStable();
    http.expectOne(LIST).flush([marvel, col('w', 'Weekend', 4)]);
  });

  it.runIf(!FULL_BUILD)('the normal build has no Only hidden option and no hidden marks', async () => {
    await render([col('h', 'Secret', 2, [], { hidden: true }), marvel]);
    expect(el().querySelector('.hidden-only')).toBeNull();
    expect(names()).toEqual(['Marvel', 'Secret']);
    expect(el().querySelector('.collection svg.mark')).toBeNull();
  });

  it.runIf(FULL_BUILD)('the full build marks hidden collections and Only hidden keeps only them (hidden=1)', async () => {
    await render([col('h', 'Secret', 2, [], { hidden: true }), marvel]);
    expect(names()).toEqual(['Marvel', 'Secret']);
    expect(el().querySelectorAll('.collection svg.mark').length).toBe(1);
    (el().querySelector('.hidden-only') as HTMLButtonElement).click();
    await harness.fixture.whenStable();
    http.expectNone(LIST);
    expect(url()).toBe('/collections?hidden=1');
    expect(names()).toEqual(['Secret']);
    expect(count()).toBe('1 collection');
    // the state of the page stays with the option
    await pick('sort-select', 'Most members');
    expect(url()).toBe('/collections?sort=members&hidden=1');
    (el().querySelector('.hidden-only') as HTMLButtonElement).click();
    await harness.fixture.whenStable();
    expect(url()).toBe('/collections?sort=members');
    expect(names().length).toBe(2);
  });

  it.runIf(FULL_BUILD)('the full build has no Hide or Show item in the card menu', async () => {
    await render([col('h', 'Secret', 2, [], { hidden: true })]);
    await openMenu();
    expect(menuItems().map((b) => b.textContent?.trim())).toEqual(['Edit…', 'Add to collection…', 'Delete…']);
  });
});
