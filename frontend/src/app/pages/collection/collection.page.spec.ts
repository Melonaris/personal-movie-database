import { Component } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { Collection, CollectionDetail } from '../../models/collection.model';
import { Entry } from '../../models/entry.model';
import { RankingOverlayService } from '../../services/ranking-overlay.service';
import { NORMAL_FIELDS, normalEntry, page } from '../../testing/test-entries';
import { CollectionPage } from './collection.page';

const LIST = '/api/collections';

@Component({ template: '' })
class Stub {}

function col(id: string, name: string, memberCount = 2, parentIds: string[] = [], extra: Partial<Collection> = {}): Collection {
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

const detailOf = (collection: Collection, parents: Collection[] = [], children: Collection[] = []): CollectionDetail => ({
  collection,
  parents: parents.map((p) => ({ id: p.id, name: p.name })),
  children,
  entryIds: [],
});

const movie = (id: string, title: string): Entry => ({ ...normalEntry(id, title), status: 'WANT_TO_WATCH' });

describe('CollectionPage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'collections/:id', component: CollectionPage },
          { path: 'collections', component: Stub },
        ]),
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
    localStorage.clear();
    document.querySelectorAll('.cdk-overlay-container').forEach((c) => (c.innerHTML = ''));
    http.verify();
  });

  const el = () => harness.routeNativeElement as HTMLElement;
  const url = () => TestBed.inject(Router).url;
  const crumbs = () => [...el().querySelectorAll('.breadcrumb li')].map((li) => li.textContent?.trim());
  const rows = () => [...el().querySelectorAll('.entry-row')] as HTMLElement[];
  const titles = () => rows().map((r) => r.getAttribute('aria-label') ?? r.textContent?.trim());
  const cards = () => [...el().querySelectorAll('.collection')] as HTMLElement[];
  const snack = () => document.querySelector('.mat-mdc-simple-snack-bar .mat-mdc-snack-bar-label')?.textContent?.trim();
  const menuItems = () => [...document.querySelectorAll('.mat-mdc-menu-panel button[mat-menu-item]')] as HTMLButtonElement[];
  const menuItem = (label: string) => menuItems().find((b) => b.textContent?.trim().includes(label))!;
  const entriesUrl = (id: string) => (r: { url: string }) => r.url === `${LIST}/${id}/entries`;

  /** Opens `to` and answers the list, the collection and (unless `entries` is null) its entries. */
  async function render(
    id: string,
    list: Collection[],
    detail: CollectionDetail | null,
    entries: Entry[] | null = [],
    to = `/collections/${id}`,
  ): Promise<void> {
    harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(to);
    await harness.fixture.whenStable();
    await answer(id, list, detail, entries);
  }

  async function answer(id: string, list: Collection[], detail: CollectionDetail | null, entries: Entry[] | null): Promise<void> {
    http.expectOne(LIST).flush(list);
    const req = http.expectOne(`${LIST}/${id}`);
    if (detail) req.flush(detail);
    else req.flush({}, { status: 404, statusText: 'Not Found' });
    await harness.fixture.whenStable();
    if (detail && entries) {
      http.expectOne(entriesUrl(id)).flush(page(entries));
      await harness.fixture.whenStable();
    }
  }

  async function openRowMenu(index = 0): Promise<void> {
    (el().querySelectorAll('.entry-row')[index]?.closest('app-library-item')?.querySelector('.more') as HTMLButtonElement).click();
    await harness.fixture.whenStable();
  }

  const marvel = col('m', 'Marvel', 3, [], { childCount: 1, entryCount: 2 });
  const phase1 = col('p1', 'Phase 1', 2, ['m']);

  it('loads the list, the collection and its entries by title, and shows the header, counts and sections', async () => {
    await render('m', [marvel, phase1], detailOf(marvel, [], [phase1]), [movie('e1', 'Iron Man'), movie('e2', 'Thor')]);
    expect(el().querySelector('app-collection-header .title')?.textContent).toContain('Marvel');
    expect(el().querySelector('.counts')?.textContent?.trim()).toBe('3 members · 1 collection · 2 entries');
    expect(el().querySelector('.top-level')?.textContent?.trim()).toBe('Top level');
    expect(cards().length).toBe(1);
    expect(rows().length).toBe(2);
    expect(el().querySelector('#entries-heading')?.textContent).toContain('2');
  });

  it('the breadcrumb follows via; a child card extends it', async () => {
    await render('m', [marvel, phase1], detailOf(marvel, [], [phase1]), [], '/collections/m?via=x');
    expect(crumbs()).toEqual(['Collections', 'Marvel']);
    expect(el().querySelector('.breadcrumb [aria-current=page]')?.textContent?.trim()).toBe('Marvel');
    const link = cards()[0].querySelector('.collection-link') as HTMLAnchorElement;
    expect(link.getAttribute('href')).toBe('/collections/p1?via=m');
  });

  it('a valid via shows its steps as links; a stale step drops the steps before it', async () => {
    const saga = col('s', 'Sagas', 1, [], { childCount: 1, entryCount: 0 });
    const m = col('m', 'Marvel', 3, ['s'], { childCount: 1, entryCount: 2 });
    await render('p1', [saga, m, phase1], detailOf(phase1, [m]), [], '/collections/p1?via=s,m');
    expect(crumbs()).toEqual(['Collections', 'Sagas', 'Marvel', 'Phase 1']);
    const hrefs = [...el().querySelectorAll('.breadcrumb a')].map((a) => a.getAttribute('href'));
    expect(hrefs).toEqual(['/collections', '/collections/s', '/collections/m?via=s']);
  });

  it('a via naming something that is not a parent starts the trail after it', async () => {
    await render('p1', [marvel, phase1], detailOf(phase1, [marvel]), [], '/collections/p1?via=zzz,m');
    expect(crumbs()).toEqual(['Collections', 'Marvel', 'Phase 1']);
    await harness.fixture.whenStable();
  });

  it('a collection that does not exist says so with a link to all collections', async () => {
    await render('nope', [marvel], null);
    expect(el().textContent).toContain('This collection does not exist.');
    expect((el().querySelector('.all-collections') as HTMLAnchorElement).getAttribute('href')).toBe('/collections');
    expect(el().querySelector('app-collection-header')).toBeNull();
  });

  it('Show Movies sends type=MOVIE and the URL, Collections is offered only with sub-collections', async () => {
    await render('m', [marvel, phase1], detailOf(marvel, [], [phase1]), [movie('e1', 'Iron Man')]);
    const options = () => [...el().querySelectorAll('.show-filter [role=radio]')].map((o) => o.textContent?.trim());
    expect(options()).toEqual(['All', 'Collections', 'Entries', 'Movies', 'Series']);
    ([...el().querySelectorAll('.show-filter [role=radio]')].find((o) => o.textContent?.trim() === 'Movies') as HTMLElement).click();
    await harness.fixture.whenStable();
    expect(url()).toBe('/collections/m?show=movies');
    http.expectOne((r) => entriesUrl('m')(r) && r.params.get('type') === 'MOVIE').flush(page([movie('e1', 'Iron Man')]));
    await harness.fixture.whenStable();
    expect(el().querySelector('.collections')).toBeNull();
  });

  it('a collection without sub-collections has no Collections option, and Show Collections falls back to All', async () => {
    await render('p1', [phase1], detailOf(phase1), [movie('e1', 'Iron Man')], '/collections/p1?show=collections');
    expect([...el().querySelectorAll('.show-filter [role=radio]')].map((o) => o.textContent?.trim())).toEqual([
      'All',
      'Entries',
      'Movies',
      'Series',
    ]);
    expect(rows().length).toBe(1);
  });

  it('Show Collections lists only the sub-collections and asks for no entries', async () => {
    await render('m', [marvel, phase1], detailOf(marvel, [], [phase1]), null, '/collections/m?show=collections');
    http.expectNone(entriesUrl('m'));
    expect(cards().length).toBe(1);
    expect(el().querySelector('.entries-section')).toBeNull();
  });

  it('says what an empty filter means', async () => {
    await render('p1', [phase1], detailOf(phase1), [], '/collections/p1?show=series');
    expect(el().querySelector('.empty')?.textContent?.trim()).toBe('No series in Phase 1.');
  });

  it('pages the entries: page and size in the URL and in the request', async () => {
    await render('p1', [phase1], detailOf(phase1), null, '/collections/p1?page=2&size=50');
    const req = http.expectOne(entriesUrl('p1'));
    expect(req.request.params.get('page')).toBe('1');
    expect(req.request.params.get('size')).toBe('50');
    req.flush({ items: [movie('e1', 'Thor')], total: 60, page: 1, size: 50 });
    await harness.fixture.whenStable();
    expect(el().querySelector('mat-paginator')).not.toBeNull();
  });

  it('the view switch shows cards, writes view=cards and remembers it', async () => {
    await render('p1', [phase1], detailOf(phase1), [movie('e1', 'Thor')]);
    expect(el().querySelector('.items.rows')).not.toBeNull();
    (el().querySelector('.view-switch [role=radio][aria-label="Card view"]') as HTMLElement).click();
    await harness.fixture.whenStable();
    expect(url()).toBe('/collections/p1?view=cards');
    expect(localStorage.getItem('pmdb.collection-view')).toBe('cards');
    expect(el().querySelector('.items.cards')).not.toBeNull();
  });

  it('an entry row menu has the library quick actions, a divider and Remove from the collection', async () => {
    await render('p1', [phase1], detailOf(phase1), [movie('e1', 'Thor')]);
    await openRowMenu();
    expect(menuItems().map((b) => b.textContent?.trim())).toEqual(['checkMark as watched', 'collections_bookmarkAdd to collection…', 'link_offRemove from Phase 1']);
    expect(document.querySelector('.collection-page-menu mat-divider')).not.toBeNull();
  });

  it('Mark as watched in the row menu logs the viewing and loads the entries again', async () => {
    await render('p1', [phase1], detailOf(phase1), [movie('e1', 'Thor')]);
    await openRowMenu();
    menuItem('Mark as watched').click();
    http.expectOne((r) => r.method === 'POST' && r.url.includes('/api/entries/e1/')).flush({ id: 'v1', watchedOn: '2026-11-28' });
    await harness.fixture.whenStable();
    http.expectOne(entriesUrl('p1')).flush(page([movie('e1', 'Thor')]));
    await harness.fixture.whenStable();
    expect(snack()).toContain('Thor');
  });

  it('Remove takes the entry out at once with Undo, and Undo puts it back', async () => {
    await render('p1', [phase1], detailOf(phase1), [movie('e1', 'Thor'), movie('e2', 'Dune')]);
    const confirm = vi.spyOn(window, 'confirm');
    await openRowMenu();
    menuItem('Remove from Phase 1').click();
    http.expectOne((r) => r.method === 'DELETE' && r.url === `${LIST}/p1/entries/e1`).flush(null, { status: 204, statusText: 'No Content' });
    await harness.fixture.whenStable();
    await answer('p1', [col('p1', 'Phase 1', 1, ['m'])], detailOf(phase1), [movie('e2', 'Dune')]);
    expect(confirm).not.toHaveBeenCalled();
    expect(snack()).toBe('Removed "Thor" from Phase 1.');
    expect(rows().length).toBe(1);
    (document.querySelector('.mat-mdc-snack-bar-action') as HTMLButtonElement).click();
    http.expectOne((r) => r.method === 'PUT' && r.url === `${LIST}/p1/entries/e1`).flush(null, { status: 204, statusText: 'No Content' });
    await harness.fixture.whenStable();
    await answer('p1', [phase1], detailOf(phase1), [movie('e1', 'Thor'), movie('e2', 'Dune')]);
    expect(rows().length).toBe(2);
  });

  it('Remove of the last member asks first, says the collection is deleted, and goes to the trail', async () => {
    const only = col('p1', 'Phase 1', 1, ['m']);
    await render('p1', [marvel, only], detailOf(only, [marvel]), [movie('e1', 'Thor')], '/collections/p1?via=m');
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false);
    await openRowMenu();
    menuItem('Remove from Phase 1').click();
    await harness.fixture.whenStable();
    expect(confirm).toHaveBeenCalledWith(expect.stringContaining('Remove "Thor" from Phase 1? Phase 1 has nothing else in it'));
    expect(confirm.mock.calls[0][0]).toContain("This can't be undone.");
    http.expectNone((r) => r.method === 'DELETE');
    confirm.mockReturnValue(true);
    await openRowMenu();
    menuItem('Remove from Phase 1').click();
    http.expectOne((r) => r.method === 'DELETE' && r.url === `${LIST}/p1/entries/e1`).flush(null, { status: 204, statusText: 'No Content' });
    await harness.fixture.whenStable();
    // the collection is gone now; Marvel still exists
    const marvelAfter = col('m', 'Marvel', 1, [], { entryCount: 1 });
    http.expectOne(LIST).flush([marvelAfter]);
    http.expectOne(`${LIST}/p1`).flush({}, { status: 404, statusText: 'Not Found' });
    await harness.fixture.whenStable();
    expect(url()).toBe('/collections/m');
    expect(snack()).toBe('Removed "Thor" from Phase 1. Phase 1 was deleted.');
    await answer('m', [marvelAfter], detailOf(marvelAfter), [movie('e9', 'Dune')]);
  });

  it('Delete in the header asks, deletes and goes to all collections when there is no trail', async () => {
    await render('p1', [phase1], detailOf(phase1), [movie('e1', 'Thor')]);
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(true);
    (el().querySelector('.more-actions') as HTMLButtonElement).click();
    await harness.fixture.whenStable();
    menuItem('Delete…').click();
    expect(confirm.mock.calls[0][0]).toContain('Delete the collection "Phase 1"?');
    http.expectOne((r) => r.method === 'DELETE' && r.url === `${LIST}/p1`).flush(null, { status: 204, statusText: 'No Content' });
    await harness.fixture.whenStable();
    http.expectOne(LIST).flush([]);
    http.expectOne(`${LIST}/p1`).flush({}, { status: 404, statusText: 'Not Found' });
    await harness.fixture.whenStable();
    expect(url()).toBe('/collections');
    expect(snack()).toBe('Deleted "Phase 1".');
  });

  it('Delete in the header goes to the last collection of the trail that still exists', async () => {
    await render('p1', [marvel, phase1], detailOf(phase1, [marvel]), [], '/collections/p1?via=m');
    vi.spyOn(window, 'confirm').mockReturnValue(true);
    (el().querySelector('.more-actions') as HTMLButtonElement).click();
    await harness.fixture.whenStable();
    menuItem('Delete…').click();
    http.expectOne((r) => r.method === 'DELETE' && r.url === `${LIST}/p1`).flush(null, { status: 204, statusText: 'No Content' });
    await harness.fixture.whenStable();
    const marvelAfter = col('m', 'Marvel', 1, [], { entryCount: 1 });
    http.expectOne(LIST).flush([marvelAfter]);
    http.expectOne(`${LIST}/p1`).flush({}, { status: 404, statusText: 'Not Found' });
    await harness.fixture.whenStable();
    expect(url()).toBe('/collections/m');
    await answer('m', [marvelAfter], detailOf(marvelAfter), []);
  });

  it('a sub-collection card menu: Edit, Add to collection, Delete, a divider, Remove from this collection', async () => {
    await render('m', [marvel, phase1], detailOf(marvel, [], [phase1]), []);
    (cards()[0].querySelector('.more') as HTMLButtonElement).click();
    await harness.fixture.whenStable();
    expect(menuItems().map((b) => b.textContent?.trim())).toEqual([
      'Edit…',
      'Add to collection…',
      'Delete…',
      'link_offRemove from Marvel',
    ]);
  });

  it('Remove of a sub-collection with other members keeps the page and offers Undo', async () => {
    await render('m', [marvel, phase1], detailOf(marvel, [], [phase1]), []);
    (cards()[0].querySelector('.more') as HTMLButtonElement).click();
    await harness.fixture.whenStable();
    menuItem('Remove from Marvel').click();
    http.expectOne((r) => r.method === 'DELETE' && r.url === `${LIST}/m/children/p1`).flush(null, { status: 204, statusText: 'No Content' });
    await harness.fixture.whenStable();
    const after = col('m', 'Marvel', 2, [], { entryCount: 2 });
    await answer('m', [after, col('p1', 'Phase 1', 2)], detailOf(after), []);
    expect(snack()).toBe('Removed "Phase 1" from Marvel.');
    expect(cards().length).toBe(0);
  });

  const dialog = () => document.querySelector('.cdk-overlay-container [role=dialog]') as HTMLElement | null;

  it('Edit in the header saves only the changed fields and loads the page again', async () => {
    await render('p1', [phase1], detailOf(phase1), []);
    (el().querySelector('.edit-button') as HTMLButtonElement).click();
    await harness.fixture.whenStable();
    const name = dialog()!.querySelector('input[name=name]') as HTMLInputElement;
    expect(name.value).toBe('Phase 1');
    name.value = 'Phase One';
    name.dispatchEvent(new Event('input'));
    (dialog()!.querySelector('.submit') as HTMLButtonElement).click();
    const save = http.expectOne(`${LIST}/p1`);
    expect(save.request.method).toBe('PATCH');
    expect(save.request.body).toEqual({ name: 'Phase One' });
    save.flush({ ...phase1, name: 'Phase One' });
    await harness.fixture.whenStable();
    const renamed = { ...phase1, name: 'Phase One' };
    await answer('p1', [renamed], detailOf(renamed), []);
    expect(dialog()).toBeNull();
    expect(el().querySelector('app-collection-header .title')?.textContent).toContain('Phase One');
  });

  it('Add to collection in the header puts this collection into the picked one, with Undo', async () => {
    const comfort = col('c', 'Comfort watches', 9);
    await render('p1', [comfort, phase1], detailOf(phase1), []);
    (el().querySelector('.more-actions') as HTMLButtonElement).click();
    await harness.fixture.whenStable();
    menuItem('Add to collection…').click();
    await harness.fixture.whenStable();
    const field = dialog()!.querySelector('input') as HTMLInputElement;
    field.value = 'comf';
    field.dispatchEvent(new Event('input'));
    await harness.fixture.whenStable();
    (dialog()!.querySelector('[role=option]') as HTMLElement).click();
    await harness.fixture.whenStable();
    http.expectOne((r) => r.method === 'PUT' && r.url === `${LIST}/c/children/p1`).flush(null, { status: 204, statusText: 'No Content' });
    await harness.fixture.whenStable();
    const moved = { ...phase1, parentIds: ['c', 'm'] };
    await answer('p1', [comfort, moved], detailOf(moved, [comfort]), []);
    expect(snack()).toBe('Added "Phase 1" to Comfort watches.');
    expect(el().querySelector('ul[aria-label="In collections"]')?.textContent).toContain('Comfort watches');
  });

  it('shows an error when the collection cannot be loaded', async () => {
    harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/collections/m');
    await harness.fixture.whenStable();
    http.expectOne(LIST).flush([]);
    http.expectOne(`${LIST}/m`).flush({ message: 'boom' }, { status: 500, statusText: 'Server Error' });
    await harness.fixture.whenStable();
    expect(el().querySelector('.error[role=alert]')).not.toBeNull();
    expect(el().textContent).not.toContain('does not exist');
  });

  it('an entry row menu has Add to collection… too: it puts the entry into the picked collection, with Undo', async () => {
    const comfort = col('c', 'Comfort watches', 9);
    await render('p1', [comfort, phase1], detailOf(phase1), [movie('e1', 'Thor')]);
    await openRowMenu();
    menuItem('Add to collection…').click();
    http.expectOne(LIST).flush([comfort, phase1]);
    http.expectOne('/api/entries/e1/collections').flush([phase1]);
    await harness.fixture.whenStable();
    const dlg = document.querySelector('.cdk-overlay-container [role=dialog]') as HTMLElement;
    // the collection the entry is in is not offered
    const field = dlg.querySelector('input') as HTMLInputElement;
    field.value = 'phase';
    field.dispatchEvent(new Event('input'));
    await harness.fixture.whenStable();
    expect(dlg.querySelector('[role=option]')?.textContent).not.toContain('Phase 1');
    field.value = 'comf';
    field.dispatchEvent(new Event('input'));
    await harness.fixture.whenStable();
    (dlg.querySelector('[role=option]') as HTMLElement).click();
    await harness.fixture.whenStable();
    http.expectOne((r) => r.method === 'PUT' && r.url === `${LIST}/c/entries/e1`).flush(null, { status: 204, statusText: 'No Content' });
    await harness.fixture.whenStable();
    await answer('p1', [comfort, phase1], detailOf(phase1), [movie('e1', 'Thor')]);
    expect(snack()).toBe('Added "Thor" to Comfort watches.');
  });

  describe('the add wizard (step 28.10)', () => {
    const pageOf = () => harness.routeDebugElement!.componentInstance as CollectionPage;
    const addEl = () => document.querySelector('.add-dialog');
    const closed = () => vi.waitFor(() => expect(addEl()).toBeNull());
    const thor = [movie('e1', 'Thor')];
    const here = () => detailOf(phase1, [marvel]);

    /** The Fill wizard opened: it loads the fields, then the list and this collection. */
    async function fillOpened() {
      await vi.waitFor(() => expect(addEl()?.querySelector('app-add-page') ?? null).not.toBeNull());
      (await vi.waitFor(() => http.expectOne('/api/fields'))).flush(NORMAL_FIELDS);
      http.expectOne(LIST).flush([marvel, phase1]);
      http.expectOne(`${LIST}/p1`).flush({ ...here(), entryIds: ['e1'] });
      await harness.fixture.whenStable();
    }

    it('+ Add entries writes add=1 and opens Fill for this collection; closing loads again and focuses Add entries', async () => {
      await render('p1', [marvel, phase1], here(), thor);
      const button = el().querySelector('.add-entries') as HTMLButtonElement;
      expect(button.textContent?.trim()).toContain('Add entries');
      button.click();
      await harness.fixture.whenStable();
      expect(url()).toBe('/collections/p1?add=1');
      await fillOpened();
      expect(addEl()?.querySelector('.fill-step .step-heading')?.textContent?.trim()).toBe('Add to Phase 1');
      pageOf().addDialog!.close({ changed: true });
      await closed();
      await harness.fixture.whenStable();
      expect(url()).toBe('/collections/p1');
      await answer('p1', [marvel, phase1], here(), [...thor, movie('e2', 'Loki')]);
      expect(rows().length).toBe(2);
      await vi.waitFor(() => expect(document.activeElement).toBe(el().querySelector('.add-entries')));
    });

    it('add=1 in the URL opens it once the collection is there; going back in the history closes it', async () => {
      await render('p1', [marvel, phase1], here(), thor, '/collections/p1?add=1');
      await fillOpened();
      await harness.navigateByUrl('/collections/p1');
      await closed();
      await answer('p1', [marvel, phase1], here(), thor);
      expect(url()).toBe('/collections/p1');
    });

    it('closed without anything done, it still loads again (nothing is lost) and removes add from the URL', async () => {
      await render('p1', [marvel, phase1], here(), thor, '/collections/p1?add=1');
      await fillOpened();
      (addEl()!.querySelector('.add-close') as HTMLButtonElement).click();
      await closed();
      await harness.fixture.whenStable();
      expect(url()).toBe('/collections/p1');
      await answer('p1', [marvel, phase1], here(), thor);
    });

    it('removing the last member in the wizard deleted the collection: the page leaves with the message', async () => {
      await render('p1', [marvel, phase1], here(), thor, '/collections/p1?add=1');
      await fillOpened();
      pageOf().addDialog!.close({ changed: true, deleted: 'Removed "Thor" from Phase 1. Phase 1 was deleted.' });
      await closed();
      await harness.fixture.whenStable();
      await answer('p1', [marvel], null, null);
      await harness.fixture.whenStable();
      expect(url()).toBe('/collections');
      expect(snack()).toBe('Removed "Thor" from Phase 1. Phase 1 was deleted.');
    });

    it('a run\u2019s new eligible entries get one ranking overlay', async () => {
      const rank = vi.spyOn(TestBed.inject(RankingOverlayService), 'openForNewEntries').mockResolvedValue(0);
      await render('p1', [marvel, phase1], here(), thor, '/collections/p1?add=1');
      await fillOpened();
      const before = { needsRounds: true, canRank: true, unranked: 1 };
      // closed by Escape: the wizard's outcome is read
      vi.spyOn(pageOf().addDialog!.componentInstance, 'outcome').mockReturnValue({
        changed: true,
        rankingRun: { entryIds: ['e2'], before },
      });
      pageOf().addDialog!.close();
      await closed();
      expect(rank).toHaveBeenCalledWith(['e2'], before);
      await harness.fixture.whenStable();
      await answer('p1', [marvel, phase1], here(), thor);
    });

    it('New sub-collection opens the New collection step with this one as the parent; a new one shows with a message', async () => {
      await render('p1', [marvel, phase1], here(), thor);
      (el().querySelector('.new-sub-button') as HTMLButtonElement).click();
      await vi.waitFor(() => expect(addEl()?.querySelector('app-add-page') ?? null).not.toBeNull());
      (await vi.waitFor(() => http.expectOne('/api/fields'))).flush(NORMAL_FIELDS);
      http.expectOne(LIST).flush([marvel, phase1]);
      await harness.fixture.whenStable();
      expect(url()).toBe('/collections/p1');
      expect(addEl()?.querySelector('.collection-step .step-heading')?.textContent?.trim()).toBe('New collection');
      expect([...addEl()!.querySelectorAll('.collection-step .chip-name')].map((c) => c.textContent?.trim())).toEqual([
        'Phase 1',
      ]);
      pageOf().addDialog!.close({ collection: { id: 'p2', name: 'Thor films' } });
      await closed();
      const child = col('p2', 'Thor films', 1, ['p1']);
      await answer('p1', [marvel, { ...phase1, childCount: 1 }, child], detailOf(phase1, [marvel], [child]), thor);
      expect(snack()).toBe('Created "Thor films".');
      await vi.waitFor(() =>
        expect(document.activeElement).toBe(el().querySelector('.collection[data-id="p2"] .collection-link')),
      );
    });

    it('New sub-collection closed without anything done loads nothing', async () => {
      await render('p1', [marvel, phase1], here(), thor);
      (el().querySelector('.new-sub-button') as HTMLButtonElement).click();
      await vi.waitFor(() => expect(addEl()?.querySelector('app-add-page') ?? null).not.toBeNull());
      (await vi.waitFor(() => http.expectOne('/api/fields'))).flush(NORMAL_FIELDS);
      http.expectOne(LIST).flush([marvel, phase1]);
      pageOf().addDialog!.close();
      await closed();
      http.expectNone(LIST);
    });
  });
});
