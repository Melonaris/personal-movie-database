import { Location } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { By } from '@angular/platform-browser';
import { MatSelect } from '@angular/material/select';
import { LibrarySortComponent } from '../../components/library-sort/library-sort.component';
import { FULL_BUILD } from '../../testing/build-variant';
import { FULL_FIELDS, NORMAL_FIELDS, fullEntry, normalEntry, page } from '../../testing/test-entries';
import { QueryGroup, SavedSearch } from '../../models/search.model';
import { RELEASE_DATE, STATUS } from '../../testing/test-fields';
import { newCondition, newGroup } from '../../utils/search-query';
import { START_NOTE_STATE } from '../../utils/watch-format';
import { RankingOverlayService } from '../../services/ranking-overlay.service';
import { ListPage, TYPING_DELAY_MS, VIEW_STORAGE_KEY } from './list.page';

const SEARCH = '/api/entries/search';

describe('ListPage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([{ path: '', component: ListPage }]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
    localStorage.clear();
    http.verify();
  });

  /** Opens the library at `url`, answers the field list and the first search. */
  async function render(fields: object[], entries: object, url = '/'): Promise<TestRequest> {
    harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url, ListPage);
    http.expectOne('/api/fields').flush(fields);
    const req = http.expectOne(SEARCH);
    req.flush(entries);
    await harness.fixture.whenStable();
    return req;
  }

  const el = () => harness.routeNativeElement as HTMLElement;
  const component = () => harness.routeDebugElement!.componentInstance as ListPage;
  const url = () => TestBed.inject(Router).url;
  /** The sort control (`components/library-sort`); the page puts what it emits into the URL. */
  const sorter = () =>
    harness.routeDebugElement!.query(By.directive(LibrarySortComponent)).componentInstance as LibrarySortComponent;

  /** The Status dropdown (the quick filter): its shown text, its options, and picking one by its label. */
  const statusText = () => el().querySelector('.status-select .mat-mdc-select-value-text')?.textContent?.trim();
  const openStatus = async () => {
    (el().querySelector('.status-select') as HTMLElement).click();
    await harness.fixture.whenStable();
    return [...document.querySelectorAll('mat-option')] as HTMLElement[];
  };
  const quickLabels = async () => {
    const labels = (await openStatus()).map((o) => o.textContent?.trim());
    (document.querySelector('.cdk-overlay-backdrop') as HTMLElement).click();
    await harness.fixture.whenStable();
    return labels;
  };
  const pickStatus = async (label: string) => {
    (await openStatus()).find((o) => o.textContent?.trim() === label)!.click();
    await harness.fixture.whenStable();
  };
  const press = (target: HTMLElement, key: string) =>
    target.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true }));

  /** Back and forward: the router follows the location's popstate (in an app it starts listening at bootstrap). */
  function history(): Location {
    TestBed.inject(Router).setUpLocationChangeListener();
    return TestBed.inject(Location);
  }

  /** The router navigates for a popstate in a timer of its own. */
  async function popped(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await harness.fixture.whenStable();
  }

  /** Takes the one pending search and answers it. */
  async function answer(entries: object = page([])): Promise<TestRequest> {
    const req = http.expectOne(SEARCH);
    req.flush(entries);
    await harness.fixture.whenStable();
    return req;
  }

  async function navigate(to: string, entries: object = page([])): Promise<TestRequest> {
    await harness.navigateByUrl(to);
    return answer(entries);
  }

  it('loads the library through the search endpoint with the default sort and no filter', async () => {
    const req = await render(NORMAL_FIELDS, page([normalEntry('1', 'Heat')]));
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ sort: [{ field: 'title', dir: 'ASC' }], page: 0, size: 50 });
  });

  it('normal mode renders no hidden icon and no hidden filter', async () => {
    await render(NORMAL_FIELDS, page([normalEntry('1', 'Heat'), normalEntry('2', 'Ronin')]));
    expect(el().querySelectorAll('.entry-row').length).toBe(2);
    expect(el().querySelector('.hidden-icon')).toBeNull();
    expect(el().querySelector('.hidden-filter')).toBeNull();
    expect(el().textContent).not.toMatch(/hidden/i);
    expect(el().textContent).toContain('Movie · 1995');
    expect(el().querySelector('app-status-pill')).toBeNull(); // Watched has no pill
  });

  it.runIf(FULL_BUILD)('full mode marks hidden entries with the icon and offers the hidden filter', async () => {
    await render(FULL_FIELDS, page([fullEntry('1', 'Heat', false), fullEntry('2', 'Secret', true)]));
    const rows = [...el().querySelectorAll('.entry-row')];
    expect(rows[0].querySelector('.hidden-icon')).toBeNull();
    expect(rows[1].querySelector('.hidden-icon')).not.toBeNull();

    (el().querySelector('button.hidden-filter') as HTMLButtonElement).click();
    await harness.fixture.whenStable();
    let req = http.expectOne(SEARCH);
    expect(req.request.body.filter).toEqual({ op: 'AND', children: [{ field: 'hidden', cmp: 'EQ', value: true }] });
    expect(req.request.body.page).toBe(0);
    req.flush(page([fullEntry('2', 'Secret', true)]));
    await harness.fixture.whenStable();
    expect(url()).toBe('/?hidden=1');
    // the filter stays on through other changes (it is in the URL), and off again leaves the condition out
    await harness.navigateByUrl('/?filter=watched&hidden=1');
    req = http.expectOne(SEARCH);
    expect(req.request.body.filter.children).toEqual([
      { field: 'status', cmp: 'EQ', value: 'WATCHED' },
      { field: 'hidden', cmp: 'EQ', value: true },
    ]);
    req.flush(page([]));
    await harness.fixture.whenStable();
    (el().querySelector('button.hidden-filter') as HTMLButtonElement).click();
    await harness.fixture.whenStable();
    req = http.expectOne(SEARCH);
    expect(req.request.body.filter).toEqual({ op: 'AND', children: [{ field: 'status', cmp: 'EQ', value: 'WATCHED' }] });
    req.flush(page([]));
  });

  it.runIf(FULL_BUILD)('full mode: Only hidden is in the URL; a URL with it turns it on; back restores it', async () => {
    await render(FULL_FIELDS, page([fullEntry('1', 'Heat', false)]));
    const chip = () => el().querySelector('button.hidden-filter') as HTMLButtonElement;
    chip().click();
    await harness.fixture.whenStable();
    let req = http.expectOne(SEARCH);
    req.flush(page([fullEntry('2', 'Secret', true)]));
    await harness.fixture.whenStable();
    expect(url()).toBe('/?hidden=1');
    expect(chip().getAttribute('aria-pressed')).toBe('true');
    // a new filter pushes an entry; back returns to the state with the toggle on
    await harness.navigateByUrl('/?hidden=1&filter=watched');
    http.expectOne(SEARCH).flush(page([]));
    await harness.fixture.whenStable();
    const location = history();
    location.back();
    await popped();
    req = http.expectOne(SEARCH);
    req.flush(page([fullEntry('2', 'Secret', true)]));
    await harness.fixture.whenStable();
    expect(url()).toBe('/?hidden=1');
    expect(chip().getAttribute('aria-pressed')).toBe('true');
    expect(req.request.body.filter).toEqual({ op: 'AND', children: [{ field: 'hidden', cmp: 'EQ', value: true }] });
    // toggling off removes the parameter
    chip().click();
    await harness.fixture.whenStable();
    http.expectOne(SEARCH).flush(page([]));
    await harness.fixture.whenStable();
    expect(url()).toBe('/');
    expect(chip().getAttribute('aria-pressed')).toBe('false');
  });

  it.runIf(FULL_BUILD)('full mode: loading a URL with hidden=1 starts with Only hidden on', async () => {
    const req = await render(FULL_FIELDS, page([fullEntry('2', 'Secret', true)]), '/?hidden=1');
    expect(req.request.body.filter).toEqual({ op: 'AND', children: [{ field: 'hidden', cmp: 'EQ', value: true }] });
    expect((el().querySelector('button.hidden-filter') as HTMLButtonElement).getAttribute('aria-pressed')).toBe('true');
  });

  it.runIf(!FULL_BUILD)('normal build: a hidden=1 in the URL is ignored (no condition, no chip)', async () => {
    const req = await render(NORMAL_FIELDS, page([normalEntry('1', 'Heat')]), '/?hidden=1');
    expect(req.request.body.filter).toBeUndefined();
    expect(el().querySelector('.hidden-filter')).toBeNull();
  });

  it.runIf(!FULL_BUILD)('the normal build has no hidden filter and no icon, even for full-mode data', async () => {
    await render(FULL_FIELDS, page([fullEntry('2', 'Secret', true)]));
    expect(el().querySelector('.hidden-icon')).toBeNull();
    expect(el().querySelector('.hidden-filter')).toBeNull();
  });

  it('shows the page of the last request when an earlier response arrives later', async () => {
    await render(NORMAL_FIELDS, page([]));
    await harness.navigateByUrl('/?filter=watched');
    await harness.navigateByUrl('/?filter=watchlist');
    const [watched, watchlist] = http.match(SEARCH);
    expect(watchlist.request.body.filter.children).toEqual([{ field: 'status', cmp: 'EQ', value: 'WANT_TO_WATCH' }]);
    watchlist.flush(page([normalEntry('2', 'Ronin')]));
    if (!watched.cancelled) watched.flush(page([normalEntry('1', 'Heat')]));
    await harness.fixture.whenStable();
    expect(component().entries().map((e) => e.title)).toEqual(['Ronin']);
    expect(el().textContent).not.toContain('Heat');
  });

  describe('quick filters, type and combination', () => {
    it('each quick filter becomes its condition and its URL parameter', async () => {
      await render(NORMAL_FIELDS, page([]));
      component().setFilter('watchlist');
      await harness.fixture.whenStable();
      let req = await answer();
      expect(url()).toBe('/?filter=watchlist');
      expect(req.request.body.filter).toEqual({
        op: 'AND',
        children: [{ field: 'status', cmp: 'EQ', value: 'WANT_TO_WATCH' }],
      });
      component().setFilter('watched');
      await harness.fixture.whenStable();
      req = await answer();
      expect(req.request.body.filter.children).toEqual([{ field: 'status', cmp: 'EQ', value: 'WATCHED' }]);
      component().setFilter('watching');
      await harness.fixture.whenStable();
      req = await answer();
      expect(req.request.body.filter.children).toEqual([{ field: 'watchthroughStatus', cmp: 'EQ', value: 'IN_PROGRESS' }]);
      component().setFilter('all');
      await harness.fixture.whenStable();
      req = await answer();
      expect(req.request.body.filter).toBeUndefined();
      expect(url()).toBe('/');
    });

    it('offers All · Watchlist · Watching · Watched in a Status dropdown after Type', async () => {
      await render(NORMAL_FIELDS, page([]));
      expect(await quickLabels()).toEqual(['All', 'Watchlist', 'Watching', 'Watched']);
      expect(statusText()).toBe('All');
      const fields = [...el().querySelectorAll('.filters mat-form-field')].map((f) => f.className);
      expect(fields[0]).toContain('type-field');
      expect(fields[1]).toContain('status-field');
    });

    it('a click on a quick filter navigates', async () => {
      await render(NORMAL_FIELDS, page([]));
      await pickStatus('Watched');
      const req = await answer();
      expect(url()).toBe('/?filter=watched');
      expect(req.request.body.filter.children).toEqual([{ field: 'status', cmp: 'EQ', value: 'WATCHED' }]);
      expect(statusText()).toBe('Watched');
    });

    it('each pick pushes a history entry; back and forward restore the filter', async () => {
      await render(NORMAL_FIELDS, page([]));
      await pickStatus('Watched');
      await answer();
      await pickStatus('Watchlist');
      await answer();
      const location = history();
      location.back();
      await popped();
      let req = await answer();
      expect(url()).toBe('/?filter=watched');
      expect(req.request.body.filter.children).toEqual([{ field: 'status', cmp: 'EQ', value: 'WATCHED' }]);
      expect(statusText()).toBe('Watched');
      location.back();
      await popped();
      req = await answer();
      expect(url()).toBe('/');
      expect(statusText()).toBe('All');
      location.forward();
      await popped();
      await answer();
      expect(url()).toBe('/?filter=watched');
      expect(statusText()).toBe('Watched');
    });

    it('Watching is not there with Type "Movies" and comes back with the series', async () => {
      await render(NORMAL_FIELDS, page([]), '/?type=movie');
      expect(await quickLabels()).toEqual(['All', 'Watchlist', 'Watched']);
            component().setType('SERIES');
      await harness.fixture.whenStable();
      await answer();
      expect(await quickLabels()).toEqual(['All', 'Watchlist', 'Watching', 'Watched']);
      component().setType('MOVIE');
      await harness.fixture.whenStable();
      await answer();
      expect(await quickLabels()).toEqual(['All', 'Watchlist', 'Watched']);
      component().setType(null);
      await harness.fixture.whenStable();
      await answer();
      expect(await quickLabels()).toEqual(['All', 'Watchlist', 'Watching', 'Watched']);
    });

    it("Watching going away while active falls back to All in the type change's navigation", async () => {
      await render(NORMAL_FIELDS, page([]), '/?filter=watching');
      component().setType('MOVIE');
      await harness.fixture.whenStable();
      const req = await answer(); // one search: one navigation
      expect(url()).toBe('/?type=movie');
      expect(req.request.body.filter.children).toEqual([{ field: 'type', cmp: 'EQ', value: 'MOVIE' }]);
      expect(req.request.body.sort).toEqual([{ field: 'title', dir: 'ASC' }]); // the default sort of All
      expect(statusText()).toBe('All');
      history().back(); // back restores both
      await popped();
      await answer();
      expect(url()).toBe('/?filter=watching');
      expect(statusText()).toBe('Watching');
    });

    it('the fallback keeps a sort picked by hand, and another filter stays as it is', async () => {
      await render(NORMAL_FIELDS, page([]), '/?filter=watching&sort=added');
      component().setType('MOVIE');
      await harness.fixture.whenStable();
      const req = await answer();
      expect(url()).toBe('/?type=movie&sort=added');
      expect(req.request.body.sort).toEqual([{ field: 'createdAt', dir: 'DESC' }]);
      await navigate('/?filter=watched');
      component().setType('MOVIE');
      await harness.fixture.whenStable();
      await answer();
      expect(url()).toBe('/?filter=watched&type=movie');
    });

    it('combines type, quick filter, title and the advanced filter with AND', async () => {
      const adv = { op: 'AND', children: [{ field: 'releaseDate', cmp: 'LT', value: '2000-01-01' }] };
      const req = await render(
        NORMAL_FIELDS,
        page([]),
        `/?q=lost&filter=watched&type=series&adv=${encodeURIComponent(JSON.stringify(adv))}`,
      );
      expect(req.request.body.filter).toEqual({
        op: 'AND',
        children: [
          adv,
          { field: 'title', cmp: 'CONTAINS', value: 'lost' },
          { field: 'status', cmp: 'EQ', value: 'WATCHED' },
          { field: 'type', cmp: 'EQ', value: 'SERIES' },
        ],
      });
      expect(component().text()).toBe('lost');
    });

    it('type goes to the search and resets the page', async () => {
      await render(NORMAL_FIELDS, page([]), '/?page=3');
      component().setType('SERIES');
      await harness.fixture.whenStable();
      const req = await answer();
      expect(req.request.body.filter.children).toEqual([{ field: 'type', cmp: 'EQ', value: 'SERIES' }]);
      expect(req.request.body.page).toBe(0);
      expect(url()).toBe('/?type=series');
    });

    it('ignores unreadable URL parameters', async () => {
      const req = await render(NORMAL_FIELDS, page([]), '/?filter=bogus&type=book&sort=%3F%3F&page=x&size=0&adv=%7Bbad');
      expect(req.request.body).toEqual({ sort: [{ field: 'title', dir: 'ASC' }], page: 0, size: 50 });
    });
  });

  describe('sort', () => {
    it('offers the Recently options and the sortable fields', async () => {
      await render(NORMAL_FIELDS, page([]));
      const select = el().querySelector('.sort-select') as HTMLElement;
      select.click();
      await harness.fixture.whenStable();
      const options = [...document.querySelectorAll('mat-option')].map((o) => o.textContent?.trim());
      expect(options).toEqual(
        expect.arrayContaining(['Recently added', 'Recently changed', 'Recently started', 'Title', 'Release date', 'Score']),
      );
      expect(options).not.toContain('Title (A–Z)');
    });

    it('changing the type to one that does not offer the sort goes back to the default sort', async () => {
      await render(NORMAL_FIELDS, page([]), '/?sort=watchStarted.asc');
      component().setType('MOVIE');
      await harness.fixture.whenStable();
      const req = await answer();
      expect(url()).toBe('/?type=movie');
      expect(req.request.body.sort).toEqual([{ field: 'title', dir: 'ASC' }]);
      // one the type still offers stays
      await navigate('/?sort=releaseDate.asc');
      component().setType('MOVIE');
      await harness.fixture.whenStable();
      await answer();
      expect(url()).toBe('/?type=movie&sort=releaseDate.asc');
    });

    it('a Recently option sorts by its field, newest first', async () => {
      await render(NORMAL_FIELDS, page([]));
      for (const [field, sort] of [
        ['createdAt', { field: 'createdAt', dir: 'DESC' }],
        ['updatedAt', { field: 'updatedAt', dir: 'DESC' }],
        ['watchStarted', { field: 'watchStarted', dir: 'DESC' }],
      ] as const) {
        sorter().setSortField(field);
        await harness.fixture.whenStable();
        const req = await answer();
        expect(req.request.body.sort).toEqual([sort]);
        expect(url()).toBe(`/?sort=${field}.desc`);
      }
    });

    it('the old preset keys in a URL still sort the same', async () => {
      const req = await render(NORMAL_FIELDS, page([]), '/?sort=release');
      expect(req.request.body.sort).toEqual([{ field: 'releaseDate', dir: 'DESC' }]);
    });

    it('a field sort starts in its own direction and the button flips it, also for Recently', async () => {
      await render(NORMAL_FIELDS, page([]));
      sorter().setSortField('releaseDate');
      await harness.fixture.whenStable();
      let req = await answer();
      expect(req.request.body.sort).toEqual([{ field: 'releaseDate', dir: 'DESC' }]);
      expect(url()).toBe('/?sort=releaseDate.desc');
      sorter().flipDir();
      await harness.fixture.whenStable();
      req = await answer();
      expect(req.request.body.sort).toEqual([{ field: 'releaseDate', dir: 'ASC' }]);
      expect(url()).toBe('/?sort=releaseDate.asc');
      sorter().setSortField('createdAt');
      await harness.fixture.whenStable();
      await answer();
      expect(el().querySelector('.sort-dir')).not.toBeNull();
      sorter().flipDir();
      await harness.fixture.whenStable();
      req = await answer();
      expect(req.request.body.sort).toEqual([{ field: 'createdAt', dir: 'ASC' }]);
    });

    it('Watching sorts by the start day, a picked sort is kept when the filter changes', async () => {
      await render(NORMAL_FIELDS, page([]));
      component().setFilter('watching');
      await harness.fixture.whenStable();
      let req = await answer();
      expect(req.request.body.sort).toEqual([{ field: 'watchStarted', dir: 'DESC' }]);
      expect(url()).toBe('/?filter=watching');
      sorter().setSortField('title');
      await harness.fixture.whenStable();
      req = await answer();
      expect(req.request.body.sort).toEqual([{ field: 'title', dir: 'ASC' }]);
      component().setFilter('watched');
      await harness.fixture.whenStable();
      req = await answer();
      expect(req.request.body.sort).toEqual([{ field: 'title', dir: 'ASC' }]);
      component().setFilter('watching');
      await harness.fixture.whenStable();
      req = await answer();
      expect(req.request.body.sort).toEqual([{ field: 'title', dir: 'ASC' }]);
      expect(url()).toBe('/?filter=watching&sort=title.asc');
    });

    it('a field sort the session cannot use falls back to the default', async () => {
      const req = await render(NORMAL_FIELDS, page([]), '/?sort=hidden.asc');
      expect(req.request.body.sort).toEqual([{ field: 'title', dir: 'ASC' }]);
    });
  });

  describe('title search', () => {
    it('filters as you type after a short pause and replaces the history entry', async () => {
      await render(NORMAL_FIELDS, page([]));
      vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
      const input = el().querySelector('.title-input') as HTMLInputElement;
      const type = (text: string) => {
        input.value = text;
        input.dispatchEvent(new Event('input'));
      };
      type('h');
      vi.advanceTimersByTime(TYPING_DELAY_MS - 1);
      type('he');
      vi.advanceTimersByTime(TYPING_DELAY_MS - 1);
      http.expectNone(SEARCH);
      type('hea');
      vi.advanceTimersByTime(TYPING_DELAY_MS);
      vi.useRealTimers();
      await harness.fixture.whenStable();
      const req = await answer();
      expect(req.request.body.filter).toEqual({
        op: 'AND',
        children: [{ field: 'title', cmp: 'CONTAINS', value: 'hea' }],
      });
      expect(url()).toBe('/?q=hea');
      // the input is not overwritten by the URL echoing its own text
      expect(input.value).toBe('hea');
      const location = TestBed.inject(Router);
      expect(location.url).toBe('/?q=hea');
    });

    it('Enter filters at once; clearing the text removes the parameter', async () => {
      await render(NORMAL_FIELDS, page([]));
      const input = el().querySelector('.title-input') as HTMLInputElement;
      input.value = '  ronin ';
      input.dispatchEvent(new Event('input'));
      (el().querySelector('form.search-row') as HTMLFormElement).dispatchEvent(new Event('submit'));
      await harness.fixture.whenStable();
      let req = await answer();
      expect(req.request.body.filter.children).toEqual([{ field: 'title', cmp: 'CONTAINS', value: 'ronin' }]);
      expect(url()).toBe('/?q=ronin');
      input.value = '';
      input.dispatchEvent(new Event('input'));
      (el().querySelector('form.search-row') as HTMLFormElement).dispatchEvent(new Event('submit'));
      await harness.fixture.whenStable();
      req = await answer();
      expect(req.request.body.filter).toBeUndefined();
      expect(url()).toBe('/');
    });

    it('back and forward put the text of the URL into the input', async () => {
      await render(NORMAL_FIELDS, page([]), '/?q=heat');
      expect((el().querySelector('.title-input') as HTMLInputElement).value).toBe('heat');
      await navigate('/?q=ronin');
      expect((el().querySelector('.title-input') as HTMLInputElement).value).toBe('ronin');
      await navigate('/');
      expect((el().querySelector('.title-input') as HTMLInputElement).value).toBe('');
    });

    it('typing resets the page', async () => {
      await render(NORMAL_FIELDS, page([]), '/?page=4');
      const input = el().querySelector('.title-input') as HTMLInputElement;
      input.value = 'x';
      input.dispatchEvent(new Event('input'));
      component().titleEntered();
      await harness.fixture.whenStable();
      const req = await answer();
      expect(req.request.body.page).toBe(0);
      expect(url()).toBe('/?q=x');
    });
  });

  describe('paging', () => {
    it('paging and the page size go to the URL (the page one-based) and the search', async () => {
      await render(NORMAL_FIELDS, { items: [normalEntry('1', 'Heat')], total: 120, page: 0, size: 50 });
      component().onPage({ pageIndex: 2, pageSize: 50, length: 120, previousPageIndex: 0 });
      await harness.fixture.whenStable();
      let req = await answer();
      expect(req.request.body.page).toBe(2);
      expect(url()).toBe('/?page=3');
      component().onPage({ pageIndex: 0, pageSize: 25, length: 120, previousPageIndex: 2 });
      await harness.fixture.whenStable();
      req = await answer();
      expect(req.request.body).toMatchObject({ page: 0, size: 25 });
      expect(url()).toBe('/?size=25');
    });

    describe('a page past the last one', () => {
      it('goes to the last page that exists, replacing the history entry, without the empty text', async () => {
        const navigateSpy = vi.spyOn(TestBed.inject(Router), 'navigate');
        await render(NORMAL_FIELDS, { items: [], total: 120, page: 8, size: 50 }, '/?q=heat&page=9');
        expect(el().querySelector('.empty')).toBeNull();
        const req = await answer({ items: [normalEntry('1', 'Heat')], total: 120, page: 2, size: 50 });
        expect(req.request.body).toMatchObject({ page: 2, size: 50 });
        expect(url()).toBe('/?q=heat&page=3');
        expect(navigateSpy).toHaveBeenCalledWith([], expect.objectContaining({ replaceUrl: true }));
        expect(el().textContent).toContain('Heat');
      });

      it('goes to the first page when everything fits on it', async () => {
        await render(NORMAL_FIELDS, { items: [], total: 5, page: 8, size: 50 }, '/?page=9');
        const req = await answer(page([normalEntry('1', 'Heat')]));
        expect(req.request.body.page).toBe(0);
        expect(url()).toBe('/');
      });

      it('does nothing on the first page', async () => {
        await render(NORMAL_FIELDS, { items: [], total: 5, page: 0, size: 50 });
        http.expectNone(SEARCH);
        expect(url()).toBe('/');
      });

      it('does nothing when the list is really empty', async () => {
        await render(NORMAL_FIELDS, { items: [], total: 0, page: 2, size: 50 }, '/?page=3');
        http.expectNone(SEARCH);
        expect(url()).toBe('/?page=3');
        expect(el().querySelector('.empty')?.textContent).toContain('No entries yet.');
      });
    });
  });

  describe('rows, cards and the episode of a series being watched', () => {
    const running = {
      id: 'p1',
      status: 'IN_PROGRESS' as const,
      currentSeason: 1,
      currentEpisode: 6,
      seasonEpisodes: 9,
      episodesWatched: 13,
      totalEpisodes: 24,
      createdAt: '2024-01-01T10:00:00Z',
    };
    const series = (id: string, title: string, watchthroughStatus?: 'IN_PROGRESS' | 'FINISHED') => ({
      ...normalEntry(id, title),
      type: 'SERIES' as const,
      ...(watchthroughStatus ? { watchthroughStatus } : {}),
    });
    const row = (id: string) => el().querySelector(`.entry-row[data-id="${id}"]`) as HTMLElement;

    it('a series being watched shows its episode, the Watching pill and the progress bar', async () => {
      await render(NORMAL_FIELDS, page([series('e1', 'Lost', 'IN_PROGRESS'), normalEntry('e2', 'Heat')]), '/?filter=watching');
      http
        .expectOne('/api/continue-watching')
        .flush([{ entry: series('e1', 'Lost', 'IN_PROGRESS'), watchthrough: running }]);
      await harness.fixture.whenStable();
      expect(row('e1').querySelector('.meta')?.textContent).toBe('Series · 1995 · S1E6 of 9');
      expect(row('e1').querySelector('app-status-pill')?.textContent?.trim()).toBe('Watching');
      expect(row('e1').querySelector('[role=progressbar]')?.getAttribute('aria-valuetext')).toBe('13 of 24 episodes');
      expect(row('e2').querySelector('[role=progressbar]')).toBeNull();
      expect(row('e2').querySelector('app-status-pill')).toBeNull();
    });

    it('asks for the progress only when the page has a series being watched', async () => {
      await render(NORMAL_FIELDS, page([series('e1', 'Lost', 'FINISHED'), normalEntry('e2', 'Heat')]));
      http.expectNone('/api/continue-watching');
      expect(el().querySelector('[role=progressbar]')).toBeNull();
    });

    it('a series without a running watchthrough in the answer keeps its pill, without episode and bar', async () => {
      await render(NORMAL_FIELDS, page([series('e1', 'Lost', 'IN_PROGRESS')]));
      http.expectOne('/api/continue-watching').flush([]);
      await harness.fixture.whenStable();
      expect(row('e1').querySelector('app-status-pill')?.textContent?.trim()).toBe('Watching');
      expect(row('e1').querySelector('.meta')?.textContent).toBe('Series · 1995');
      expect(row('e1').querySelector('[role=progressbar]')).toBeNull();
    });

    it('a failing continue-watching request only leaves the episode and the bar out', async () => {
      await render(NORMAL_FIELDS, page([series('e1', 'Lost', 'IN_PROGRESS')]));
      http.expectOne('/api/continue-watching').flush(null, { status: 500, statusText: 'Server Error' });
      await harness.fixture.whenStable();
      expect(row('e1').querySelector('app-status-pill')?.textContent?.trim()).toBe('Watching');
      expect(row('e1').querySelector('[role=progressbar]')).toBeNull();
      expect(el().querySelector('.error')).toBeNull();
    });

    it('has no "Needs input" badge anywhere, also for an entry with an open task', async () => {
      // description MISSING and needs input = a task (the Tasks page shows it)
      await render(NORMAL_FIELDS, page([normalEntry('e1', 'Heat')]));
      expect(el().textContent).not.toContain('Needs input');
      expect(el().textContent).not.toMatch(/needs input/i);
      expect(el().querySelector('.needs-input')).toBeNull();
      component().setView('cards');
      await harness.fixture.whenStable();
      expect(el().textContent).not.toMatch(/needs input/i);
    });

    it('the list is rows of links to the entries', async () => {
      await render(NORMAL_FIELDS, page([normalEntry('e1', 'Heat'), normalEntry('e2', 'Ronin')]));
      expect(el().querySelector('.results .items.rows')).not.toBeNull();
      expect([...el().querySelectorAll('.items > li > app-library-item')].map((i) => i.getAttribute('data-view'))).toEqual([
        'row',
        'row',
      ]);
      expect(row('e1').getAttribute('href')).toBe('/entries/e1');
    });
  });

  describe('the list / card switch', () => {
    const viewOption = (value: string) =>
      el().querySelector(`.view-switch [role=radio][data-value=${value}]`) as HTMLButtonElement;
    const items = () => [...el().querySelectorAll('app-library-item')].map((i) => i.getAttribute('data-view'));
    const stored = () => localStorage.getItem(VIEW_STORAGE_KEY);

    it('sits at the right end of the toolbar after the sort, icon only, list by default', async () => {
      await render(NORMAL_FIELDS, page([normalEntry('e1', 'Heat')]));
      const sort = el().querySelector('.view app-library-sort');
      expect(sort?.nextElementSibling?.classList).toContain('view-switch');
      expect(el().querySelector('.view-switch [role=radiogroup]')?.getAttribute('aria-label')).toBe('View');
      expect(viewOption('list').getAttribute('aria-label')).toBe('List view');
      expect(viewOption('cards').getAttribute('aria-label')).toBe('Card view');
      expect(viewOption('list').textContent?.trim()).toBe('list');
      expect(viewOption('list').getAttribute('aria-checked')).toBe('true');
      expect(items()).toEqual(['row']);
    });

    it('switching shows the cards, writes view=cards and the stored choice, and loads nothing', async () => {
      await render(NORMAL_FIELDS, page([normalEntry('e1', 'Heat')]));
      viewOption('cards').click();
      await harness.fixture.whenStable();
      http.expectNone(SEARCH);
      expect(url()).toBe('/?view=cards');
      expect(stored()).toBe('cards');
      expect(el().querySelector('.results .items.cards')).not.toBeNull();
      expect(items()).toEqual(['card']);
      expect(viewOption('cards').getAttribute('aria-checked')).toBe('true');
      viewOption('list').click();
      await harness.fixture.whenStable();
      expect(url()).toBe('/'); // list is not written
      expect(stored()).toBe('list');
      expect(items()).toEqual(['row']);
    });

    it('the view stays with the other parameters; back and forward restore it', async () => {
      await render(NORMAL_FIELDS, page([]));
      viewOption('cards').click();
      await harness.fixture.whenStable();
      component().setFilter('watched');
      await harness.fixture.whenStable();
      await answer();
      expect(url()).toBe('/?filter=watched&view=cards');
      const location = history();
      location.back();
      await popped();
      await answer();
      expect(url()).toBe('/?view=cards');
      location.back();
      await popped();
      expect(url()).toBe('/');
      expect(viewOption('list').getAttribute('aria-checked')).toBe('true');
      expect(stored()).toBe('list'); // what the URL shows is remembered
      location.forward();
      await popped();
      expect(viewOption('cards').getAttribute('aria-checked')).toBe('true');
    });

    it('a view in the URL wins over the stored choice and is stored', async () => {
      localStorage.setItem(VIEW_STORAGE_KEY, 'list');
      await render(NORMAL_FIELDS, page([normalEntry('e1', 'Heat')]), '/?view=cards');
      expect(items()).toEqual(['card']);
      expect(stored()).toBe('cards');
    });

    it('view=list in the URL wins over a stored card choice', async () => {
      localStorage.setItem(VIEW_STORAGE_KEY, 'cards');
      await render(NORMAL_FIELDS, page([normalEntry('e1', 'Heat')]), '/?view=list');
      expect(items()).toEqual(['row']);
      expect(stored()).toBe('list');
    });

    it('without a view in the URL the stored choice is used, and the URL then says so (one search)', async () => {
      localStorage.setItem(VIEW_STORAGE_KEY, 'cards');
      await render(NORMAL_FIELDS, page([normalEntry('e1', 'Heat')]), '/?filter=watched');
      await harness.fixture.whenStable();
      http.expectNone(SEARCH);
      expect(items()).toEqual(['card']);
      expect(url()).toBe('/?filter=watched&view=cards');
    });

    it('a storage that throws leaves the list as the default and the switch working', async () => {
      vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
        throw new Error('blocked');
      });
      vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
        throw new Error('blocked');
      });
      await render(NORMAL_FIELDS, page([normalEntry('e1', 'Heat')]));
      expect(items()).toEqual(['row']);
      viewOption('cards').click();
      await harness.fixture.whenStable();
      expect(url()).toBe('/?view=cards');
      expect(items()).toEqual(['card']);
      expect(el().querySelector('.error')).toBeNull();
    });

    it('the results fade out while a changed quick filter loads and come back as a new block', async () => {
      await render(NORMAL_FIELDS, page([normalEntry('e1', 'Heat')]));
      const before = el().querySelector('.results');
      expect(before?.classList).not.toContain('leaving');
      component().setFilter('watched');
      await harness.fixture.whenStable();
      expect(el().querySelector('.results')?.classList).toContain('leaving');
      await answer(page([normalEntry('e1', 'Heat')]));
      const after = el().querySelector('.results');
      expect(after).not.toBe(before);
      expect(after?.classList).not.toContain('leaving');
      // a change of the sort keeps the block (no fade)
      component().setSort('added');
      await harness.fixture.whenStable();
      await answer(page([normalEntry('e1', 'Heat')]));
      expect(el().querySelector('.results')).toBe(after);
      // the view switch gives a new block too
      component().setView('cards');
      await harness.fixture.whenStable();
      expect(el().querySelector('.results')).not.toBe(after);
    });

    it('a failed load does not leave the results faded out', async () => {
      await render(NORMAL_FIELDS, page([normalEntry('e1', 'Heat')]));
      component().setFilter('watched');
      await harness.fixture.whenStable();
      http.expectOne(SEARCH).flush(null, { status: 500, statusText: 'Server Error' });
      await harness.fixture.whenStable();
      expect(el().querySelector('.results')?.classList).not.toContain('leaving');
    });

    it.runIf(FULL_BUILD)('full mode marks hidden entries in the cards too', async () => {
      await render(FULL_FIELDS, page([fullEntry('1', 'Heat', false), fullEntry('2', 'Secret', true)]), '/?view=cards');
      const cards = [...el().querySelectorAll('.entry-row.card')];
      expect(cards.length).toBe(2);
      expect(cards[0].querySelector('.hidden-icon')).toBeNull();
      expect(cards[1].querySelector('.hidden-icon')).not.toBeNull();
    });

    it.runIf(!FULL_BUILD)('the normal build shows no icon in the cards, even for full-mode data', async () => {
      await render(FULL_FIELDS, page([fullEntry('2', 'Secret', true)]), '/?view=cards');
      expect(el().querySelector('.entry-row.card')).not.toBeNull();
      expect(el().querySelector('.hidden-icon')).toBeNull();
      expect(el().querySelector('app-list-options')?.children.length).toBe(0);
    });
  });

  describe('the Advanced panel', () => {
    const adv = { op: 'AND', children: [{ field: 'releaseDate', cmp: 'LT', value: '2000-01-01' }] };
    const SAVED: SavedSearch = {
      id: 's1',
      name: 'Old dramas',
      filter: adv as SavedSearch['filter'],
      sort: [{ field: 'releaseDate', dir: 'DESC' }],
    };
    const panelUrl = '/?panel=advanced';

    async function openPanel(fields: object[] = NORMAL_FIELDS, saved: SavedSearch[] = []) {
      await render(fields, page([]), panelUrl);
      http.expectOne('/api/saved-searches').flush(saved);
      await harness.fixture.whenStable();
    }

    /** Lets the pause after the last change pass. */
    async function pause() {
      vi.advanceTimersByTime(TYPING_DELAY_MS);
      vi.useRealTimers();
      await harness.fixture.whenStable();
    }

    /** Sets the query as the builder would (timers faked, so the pause can be skipped). */
    function edit(group: QueryGroup) {
      vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
      component().query.set(group);
      harness.detectChanges();
    }

    function fieldOptions(): string[] {
      component().query.set(newGroup('AND', [newCondition()]));
      harness.detectChanges();
      const select = harness.fixture.debugElement.query(By.css('.field-input')).componentInstance as MatSelect;
      return select.options.map((o) => o.value);
    }

    it('is collapsed by default: no builder and no request for the saved searches', async () => {
      await render(NORMAL_FIELDS, page([]));
      expect(el().querySelector('.advanced-panel')).toBeNull();
      expect(el().querySelector('.advanced-toggle')?.textContent?.trim()).toBe('Advanced');
      expect(el().querySelector('.advanced-toggle')?.getAttribute('aria-expanded')).toBe('false');
      expect(el().querySelector('.advanced-clear')).toBeNull();
    });

    it('the button opens and closes it, replacing the history entry, and loads the saved searches once', async () => {
      await render(NORMAL_FIELDS, page([]));
      (el().querySelector('.advanced-toggle') as HTMLButtonElement).click();
      await harness.fixture.whenStable();
      http.expectOne('/api/saved-searches').flush([SAVED]);
      http.expectNone(SEARCH); // the panel changes no request
      await harness.fixture.whenStable();
      expect(url()).toBe(panelUrl);
      expect(el().querySelector('.advanced-panel .query-group')).not.toBeNull();
      expect(el().querySelector('.advanced-toggle')?.getAttribute('aria-expanded')).toBe('true');
      expect(el().querySelector('.saved-load')?.textContent).toContain('Old dramas');
      (el().querySelector('.advanced-toggle') as HTMLButtonElement).click();
      await harness.fixture.whenStable();
      http.expectNone(SEARCH);
      expect(url()).toBe('/');
      expect(el().querySelector('.advanced-panel')).toBeNull();
      (el().querySelector('.advanced-toggle') as HTMLButtonElement).click();
      await harness.fixture.whenStable();
      http.expectNone(SEARCH);
      http.expectNone('/api/saved-searches');
    });

    it('normal mode offers no hidden field and no trace of a hidden mode', async () => {
      await openPanel(NORMAL_FIELDS);
      expect(fieldOptions()).not.toContain('hidden');
      expect(fieldOptions()).not.toContain('posterPath');
      expect(el().textContent).not.toMatch(/hidden/i);
    });

    it('offers the fields /api/fields lists, so full mode also gets the hidden field', async () => {
      await openPanel(FULL_FIELDS);
      expect(fieldOptions()).toContain('hidden');
    });

    it('conditions that become complete narrow the same list after a pause, as the first child of the AND', async () => {
      await openPanel();
      edit(newGroup('AND', [newCondition(STATUS, 'EQ', ['WATCHED'])]));
      http.expectNone(SEARCH);
      await pause();
      const req = await answer(page([normalEntry('1', 'Heat')]));
      expect(req.request.body.filter).toEqual({
        op: 'AND',
        children: [{ op: 'AND', children: [{ field: 'status', cmp: 'EQ', value: 'WATCHED' }] }],
      });
      expect(JSON.parse(new URL(url(), 'http://x').searchParams.get('adv')!)).toEqual({
        op: 'AND',
        children: [{ field: 'status', cmp: 'EQ', value: 'WATCHED' }],
      });
      expect(el().querySelectorAll('.entry-row').length).toBe(1);
      // the builder is not rebuilt from its own echo
      expect(component().query().children.length).toBe(1);
    });

    it('an incomplete condition is left out of the search and counted', async () => {
      await openPanel();
      edit(newGroup('AND', [newCondition(RELEASE_DATE, 'BETWEEN', ['2000-01-01', ''])]));
      await pause();
      http.expectNone(SEARCH);
      expect(el().querySelector('.incomplete-count')?.textContent).toContain('1 condition is incomplete');
      expect(url()).toBe(panelUrl);
    });

    it('combines the conditions with the title, the quick filter and the type', async () => {
      await render(NORMAL_FIELDS, page([]), '/?q=lost&filter=watched&type=series&panel=advanced');
      http.expectOne('/api/saved-searches').flush([]);
      await harness.fixture.whenStable();
      edit(newGroup('AND', [newCondition(RELEASE_DATE, 'LT', ['2000-01-01'])]));
      await pause();
      const req = await answer();
      expect(req.request.body.filter.children.map((c: { field?: string }) => c.field ?? 'group')).toEqual([
        'group',
        'title',
        'status',
        'type',
      ]);
    });

    it('an adv parameter fills the builder, shows "Advanced · n" when collapsed, and Clear removes the conditions', async () => {
      const req = await render(NORMAL_FIELDS, page([]), `/?adv=${encodeURIComponent(JSON.stringify(adv))}`);
      expect(req.request.body.filter.children[0]).toEqual(adv);
      expect(component().query().children.length).toBe(1);
      expect(el().querySelector('.advanced-toggle')?.textContent?.trim()).toBe('Advanced · 1');
      (el().querySelector('.advanced-clear') as HTMLButtonElement).click();
      await harness.fixture.whenStable();
      const cleared = await answer();
      expect(cleared.request.body.filter).toBeUndefined();
      expect(url()).toBe('/');
      expect(component().query().children.length).toBe(0);
      expect(el().querySelector('.advanced-toggle')?.textContent?.trim()).toBe('Advanced');
      expect(el().querySelector('.advanced-clear')).toBeNull();
    });

    it('the open panel shows only "Advanced", whatever the count', async () => {
      await render(NORMAL_FIELDS, page([]), `/?panel=advanced&adv=${encodeURIComponent(JSON.stringify(adv))}`);
      http.expectOne('/api/saved-searches').flush([]);
      await harness.fixture.whenStable();
      expect(el().querySelector('.advanced-toggle')?.textContent?.trim()).toBe('Advanced');
    });

    it('shows the errors of a rejected search under the row they belong to, whatever rows were left out', async () => {
      await openPanel();
      const incomplete = newCondition(STATUS, 'EQ', []);
      const date = newCondition(RELEASE_DATE, 'GTE', ['2015-01-01']);
      edit(newGroup('AND', [incomplete, date]));
      await pause();
      http.expectOne(SEARCH).flush(
        {
          errors: {
            'filter.children[0].children[0].value': 'must be a date',
            'sort[0].field': 'is not a known field',
          },
        },
        { status: 400, statusText: 'Bad Request' },
      );
      await harness.fixture.whenStable();
      const row = (id: number) => el().querySelector(`.query-condition[data-id="${id}"]`)!;
      expect(row(date.id).querySelector('.condition-error')?.textContent).toContain('must be a date');
      expect(row(incomplete.id).querySelector('.condition-error')).toBeNull();
      const pageErrors = el().querySelector('.error')?.textContent ?? '';
      expect(pageErrors).toContain('Sort 1 field is not a known field');
      expect(pageErrors).not.toContain('filter.children');
    });

    it('asks the services for tag and actor suggestions and passes them down', async () => {
      await openPanel();
      component().onLabelSearch({ field: 'tag', q: 'cri' });
      const tags = http.expectOne((r) => r.url === '/api/tags');
      expect(tags.request.params.get('q')).toBe('cri');
      tags.flush([{ id: 't1', name: 'crime' }]);
      expect(component().suggestions()['tag']).toEqual([{ id: 't1', name: 'crime' }]);
      component().onLabelSearch({ field: 'actor', q: 'sell' });
      const people = http.expectOne((r) => r.url === '/api/people');
      expect(people.request.params.get('q')).toBe('sell');
      people.flush([{ id: 'p1', name: 'Peter Sellers' }]);
      expect(component().suggestions()['actor']).toEqual([{ id: 'p1', name: 'Peter Sellers' }]);
      component().onLabelSearch({ field: 'title', q: 'x' });
      // step 21: studio and network values come from their own endpoints
      component().onLabelSearch({ field: 'studio', q: 'a2' });
      http.expectOne((r) => r.url === '/api/studios' && r.params.get('q') === 'a2').flush([{ id: 's1', name: 'A24' }]);
      expect(component().suggestions()['studio']).toEqual([{ id: 's1', name: 'A24' }]);
      component().onLabelSearch({ field: 'network', q: 'am' });
      http.expectOne((r) => r.url === '/api/networks').flush([{ id: 'n1', name: 'AMC' }]);
      expect(component().suggestions()['network']).toEqual([{ id: 'n1', name: 'AMC' }]);
    });

    it('keeps the tag suggestions of the last query when an earlier response arrives later', async () => {
      await openPanel();
      component().onLabelSearch({ field: 'tag', q: 'dr' });
      component().onLabelSearch({ field: 'tag', q: 'dra' });
      const [dr, dra] = http.match((r) => r.url === '/api/tags');
      dra.flush([{ id: '2', name: 'drama' }]);
      if (!dr.cancelled) dr.flush([{ id: '1', name: 'dread' }]);
      expect(component().suggestions()['tag']).toEqual([{ id: '2', name: 'drama' }]);
    });

    describe('saved searches', () => {
      it('loading one replaces the conditions and the sort, opens the panel and runs it', async () => {
        await render(NORMAL_FIELDS, page([]), '/?q=heat&filter=watched&sort=title');
        component().applySaved(SAVED);
        await harness.fixture.whenStable();
        http.expectOne('/api/saved-searches').flush([SAVED]);
        const req = await answer(page([normalEntry('1', 'Heat')]));
        expect(req.request.body).toEqual({
          filter: {
            op: 'AND',
            children: [
              adv,
              { field: 'title', cmp: 'CONTAINS', value: 'heat' },
              { field: 'status', cmp: 'EQ', value: 'WATCHED' },
            ],
          },
          sort: [{ field: 'releaseDate', dir: 'DESC' }],
          page: 0,
          size: 50,
        });
        expect(url()).toContain('panel=advanced');
        expect(url()).toContain('sort=releaseDate.desc');
        expect(component().query().children.length).toBe(1);
        harness.detectChanges();
        expect(el().querySelectorAll('.entry-row').length).toBe(1);
      });

      it('clicking a saved search loads it', async () => {
        await openPanel(NORMAL_FIELDS, [SAVED]);
        (el().querySelector('.saved-load') as HTMLButtonElement).click();
        await harness.fixture.whenStable();
        const req = await answer();
        expect(req.request.body.sort).toEqual([{ field: 'releaseDate', dir: 'DESC' }]);
        expect(req.request.body.filter.children[0]).toEqual(adv);
      });

      it('saves the advanced conditions and the sort, not the title, the quick filter or the paging', async () => {
        await render(NORMAL_FIELDS, page([]), '/?q=heat&filter=watched&type=movie&page=3&sort=changed&panel=advanced');
        http.expectOne('/api/saved-searches').flush([]);
        await harness.fixture.whenStable();
        edit(newGroup('AND', [newCondition(STATUS, 'EQ', ['WATCHED'])]));
        component().saveCurrent('Watched');
        const req = http.expectOne('/api/saved-searches');
        expect(req.request.method).toBe('POST');
        expect(req.request.body).toEqual({
          name: 'Watched',
          filter: { op: 'AND', children: [{ field: 'status', cmp: 'EQ', value: 'WATCHED' }] },
          sort: [{ field: 'updatedAt', dir: 'DESC' }],
        });
        req.flush({ id: 's2', name: 'Watched' });
        http.expectOne('/api/saved-searches').flush([{ id: 's2', name: 'Watched' }]);
        await harness.fixture.whenStable();
        expect(component().saved().map((s) => s.name)).toEqual(['Watched']);
        // the edited query also narrows the list after its pause
        await pause();
        await answer();
      });

      it('shows the errors of a rejected save', async () => {
        await openPanel();
        component().saveCurrent('x');
        http
          .expectOne('/api/saved-searches')
          .flush({ errors: { name: 'is required' } }, { status: 400, statusText: 'Bad Request' });
        await harness.fixture.whenStable();
        expect(el().querySelector('.error')?.textContent).toContain('Name is required');
      });

      it('deletes a saved search and reloads the list of them', async () => {
        await openPanel(NORMAL_FIELDS, [SAVED]);
        (el().querySelector('.saved-remove') as HTMLButtonElement).click();
        const del = http.expectOne('/api/saved-searches/s1');
        expect(del.request.method).toBe('DELETE');
        del.flush(null);
        http.expectOne('/api/saved-searches').flush([]);
        await harness.fixture.whenStable();
        harness.detectChanges();
        expect(el().querySelector('.saved-empty')).not.toBeNull();
      });
    });
  });

  describe('the add dialog', () => {
    const dialogEl = () => document.querySelector('.add-dialog');
    /**
     * The dialog is open and rendered; the session's collections it reads when it opens (step 28.11) are answered with
     * none. The dialog's content is created when the lazily loaded chunk arrives, but only its creation pass runs then
     * (static DOM such as the close icon); its first change detection (the title's binding, and the collections request
     * of its init) follows with the next scheduled tick. So the helper waits for that request, which proves the first
     * pass ran, answers it and lets the app settle before a test reads the dialog.
     */
    const opened = async () => {
      await vi.waitFor(() => expect(dialogEl()?.querySelector('app-add-page') ?? null).not.toBeNull());
      (await vi.waitFor(() => http.expectOne('/api/collections'))).flush([]);
      await harness.fixture.whenStable();
    };
    const closed = () => vi.waitFor(() => expect(dialogEl()).toBeNull());

    beforeEach(() => {
      TestBed.resetTestingModule();
      @Component({ template: '' })
      class EntryStub {}
      TestBed.configureTestingModule({
        providers: [
          provideRouter([
            { path: '', component: ListPage },
            { path: 'entries/:id', component: EntryStub },
            { path: 'collections/:id', component: EntryStub },
          ]),
          provideHttpClient(),
          provideHttpClientTesting(),
        ],
      });
      http = TestBed.inject(HttpTestingController);
    });

    it('+ Add opens the add flow over the library (add=1), the library state stays', async () => {
      await render(NORMAL_FIELDS, page([normalEntry('1', 'Heat')]), '/?q=heat&filter=watched');
      expect(dialogEl()).toBeNull();
      (el().querySelector('.add-button') as HTMLButtonElement).click();
      await harness.fixture.whenStable();
      http.expectNone(SEARCH); // opening the dialog sends no search
      await opened();
      expect(url()).toBe('/?q=heat&filter=watched&add=1');
      expect(dialogEl()?.textContent).toContain('What do you want to add?');
      expect(el().querySelectorAll('.entry-row').length).toBe(1);
    });

    it('add=1 in the URL opens it on load', async () => {
      await render(NORMAL_FIELDS, page([]), '/?add=1');
      await opened();
    });

    it('the close button closes it and keeps the library as it was', async () => {
      await render(NORMAL_FIELDS, page([]), '/?filter=watched&add=1');
      await opened();
      (dialogEl()!.querySelector('.add-close') as HTMLButtonElement).click();
      await closed();
      await harness.fixture.whenStable();
      http.expectNone(SEARCH); // closing it sends none either
      expect(url()).toBe('/?filter=watched');
    });

    it('Escape closes it', async () => {
      await render(NORMAL_FIELDS, page([]), '/?add=1');
      await opened();
      document.body.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', keyCode: 27, bubbles: true }));
      await closed();
      await harness.fixture.whenStable();
      http.expectNone(SEARCH);
      expect(url()).toBe('/');
    });

    it('saving just closes it: the library stays and reloads with the new entry', async () => {
      await render(NORMAL_FIELDS, page([]), '/?add=1');
      await opened();
      const addPage = component().addDialog!.componentInstance;
      addPage.skipTmdb();
      addPage.create({ type: 'MOVIE', title: 'Heat' });
      http.expectOne('/api/entries').flush(normalEntry('e1', 'Heat'));
      await closed();
      await harness.fixture.whenStable();
      expect(url()).toBe('/');
      http.expectOne(SEARCH).flush(page([normalEntry('e1', 'Heat')]));
      await harness.fixture.whenStable();
      expect(el().querySelector('app-library-item')).not.toBeNull();
    });

    it('step 23.8: an entry created as Watched opens its ranking rounds after the dialog closed', async () => {
      await render(NORMAL_FIELDS, page([]), '/?add=1');
      await opened();
      const rank = vi.spyOn(TestBed.inject(RankingOverlayService), 'openForNewEntry').mockResolvedValue(0);
      const before = { needsRounds: false, canRank: true, unranked: 0 };
      component().addDialog!.close({ entryId: 'e1', ranking: { before } });
      await closed();
      await harness.fixture.whenStable();
      expect(rank).toHaveBeenCalledWith('e1', before);
      expect(url()).toBe('/');
      http.expectOne(SEARCH).flush(page([]));
    });

    it('step 23.8: an entry without watch history opens no rounds', async () => {
      await render(NORMAL_FIELDS, page([]), '/?add=1');
      await opened();
      const rank = vi.spyOn(TestBed.inject(RankingOverlayService), 'openForNewEntry');
      component().addDialog!.close({ entryId: 'e1' });
      await closed();
      await harness.fixture.whenStable();
      expect(rank).not.toHaveBeenCalled();
      http.expectOne(SEARCH).flush(page([]));
    });

    it("U7: a failed start's note goes to the entry page in the navigation state", async () => {
      await render(NORMAL_FIELDS, page([]), '/?add=1');
      await opened();
      const router = TestBed.inject(Router);
      const navigate = vi.spyOn(router, 'navigate');
      component().addDialog!.close({ entryId: 'e1', note: 'Added to your watchlist, but …' });
      await closed();
      await harness.fixture.whenStable();
      expect(navigate).toHaveBeenCalledWith(['/entries', 'e1'], {
        state: { [START_NOTE_STATE]: 'Added to your watchlist, but …' },
      });
      expect(url()).toBe('/entries/e1');
    });

    it('step 28.10: it opens at the choice "What do you want to add?"', async () => {
      await render(NORMAL_FIELDS, page([]), '/?add=1');
      await opened();
      expect(dialogEl()?.querySelector('h2.dialog-title')?.textContent?.trim()).toBe('What do you want to add?');
    });

    it('step 28.10: a new collection opens its page', async () => {
      await render(NORMAL_FIELDS, page([]), '/?add=1');
      await opened();
      component().addDialog!.close({ collection: { id: 'c9', name: 'Phase 1' } });
      await closed();
      await harness.fixture.whenStable();
      expect(url()).toBe('/collections/c9');
    });

    it('step 28.10: Several entries closed by Escape: the library loads again and one overlay runs every new entry', async () => {
      await render(NORMAL_FIELDS, page([]), '/?add=1');
      await opened();
      const rank = vi.spyOn(TestBed.inject(RankingOverlayService), 'openForNewEntries').mockResolvedValue(0);
      const before = { needsRounds: true, canRank: true, unranked: 2 };
      vi.spyOn(component().addDialog!.componentInstance, 'outcome').mockReturnValue({
        changed: true,
        rankingRun: { entryIds: ['e1', 'e2'], before },
      });
      document.body.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', keyCode: 27, bubbles: true }));
      await closed();
      await harness.fixture.whenStable();
      expect(rank).toHaveBeenCalledWith(['e1', 'e2'], before);
      expect(url()).toBe('/');
      http.expectOne(SEARCH).flush(page([normalEntry('e1', 'Heat'), normalEntry('e2', 'Thor')]));
    });

    it('step 28.10: new entries of a collection that was not created are named', async () => {
      await render(NORMAL_FIELDS, page([]), '/?add=1');
      await opened();
      component().addDialog!.close({ strayEntries: 2 });
      await closed();
      await harness.fixture.whenStable();
      http.expectOne(SEARCH).flush(page([]));
      expect(document.querySelector('.mat-mdc-snack-bar-label')?.textContent?.trim()).toBe(
        '2 new entries are in your library; the collection was not created.',
      );
    });

    it('going back in the history (the URL loses add) closes it', async () => {
      await render(NORMAL_FIELDS, page([]), '/?add=1');
      await opened();
      await harness.navigateByUrl('/');
      http.expectNone(SEARCH);
      await closed();
    });

    it('leaving the library takes the dialog with it and does not navigate back', async () => {
      await render(NORMAL_FIELDS, page([]), '/?add=1');
      await opened();
      await harness.navigateByUrl('/entries/e9');
      await closed();
      await harness.fixture.whenStable();
      expect(url()).toBe('/entries/e9');
    });
  });

  describe('ranking (step 23.8)', () => {
    const menuItem = () => document.querySelector('.mat-mdc-menu-panel .rank-entries') as HTMLButtonElement | null;
    async function openMenu(status: object | null) {
      (el().querySelector('button.library-actions') as HTMLButtonElement).click();
      await harness.fixture.whenStable();
      const req = http.expectOne('/api/ranking/status');
      if (status) req.flush(status);
      else req.flush(null, { status: 500, statusText: 'Server Error' });
      await harness.fixture.whenStable();
    }

    it('the ⋯ menu has "Rank entries", which opens the overlay without a fixed end', async () => {
      await render(NORMAL_FIELDS, page([]));
      const button = el().querySelector('button.library-actions') as HTMLButtonElement;
      expect(button.getAttribute('aria-label')).toBe('More library actions');
      expect(button.closest('.search-row')).not.toBeNull();
      const open = vi.spyOn(TestBed.inject(RankingOverlayService), 'open').mockResolvedValue(0);
      await openMenu({ needsRounds: true, canRank: true, unranked: 3 });
      expect(menuItem()?.textContent?.trim()).toBe('Rank entries');
      expect(menuItem()?.getAttribute('aria-disabled')).not.toBe('true');
      menuItem()!.click();
      expect(open).toHaveBeenCalledWith();
    });

    it('is disabled with the reason below 5 eligible entries, and then opens nothing', async () => {
      await render(NORMAL_FIELDS, page([]));
      const open = vi.spyOn(TestBed.inject(RankingOverlayService), 'open');
      await openMenu({ needsRounds: false, canRank: false, unranked: 2 });
      expect(menuItem()?.getAttribute('aria-disabled')).toBe('true');
      expect(menuItem()?.textContent).toContain('Ranking starts once you have watched 5 entries');
      menuItem()!.click();
      expect(open).not.toHaveBeenCalled();
    });

    it('stays usable when the status could not be read (the overlay finds out itself)', async () => {
      await render(NORMAL_FIELDS, page([]));
      await openMenu(null);
      expect(menuItem()?.getAttribute('aria-disabled')).not.toBe('true');
      expect(menuItem()?.textContent).not.toContain('Ranking starts');
    });

    it('the list loads again whenever a ranking overlay closed, whoever opened it', async () => {
      await render(NORMAL_FIELDS, page([normalEntry('1', 'Heat')]));
      const overlay = TestBed.inject(RankingOverlayService);
      (overlay as unknown as { closedSubject: { next(n: number): void } }).closedSubject.next(2);
      const req = http.expectOne(SEARCH);
      expect(req.request.body.sort).toEqual([{ field: 'title', dir: 'ASC' }]);
      req.flush(page([{ ...normalEntry('1', 'Heat'), score: 6.25, certainty: 45, scoreRange: { low: 4, high: 8 } }]));
      await harness.fixture.whenStable();
      expect(el().querySelector('app-score-badge .value')?.textContent).toBe('6.3');
    });

    it('"Score (best first)" sorts by the score, descending', async () => {
      const req = await render(NORMAL_FIELDS, page([]), '/?sort=score');
      expect(req.request.body.sort).toEqual([{ field: 'score', dir: 'DESC' }]);
    });
  });

  describe('empty list and errors', () => {
    it('announces the result count in a status region, only once a response has arrived', async () => {
      harness = await RouterTestingHarness.create();
      await harness.navigateByUrl('/', ListPage);
      http.expectOne('/api/fields').flush(NORMAL_FIELDS);
      const status = () => el().querySelector('[role="status"]') as HTMLElement;
      expect(status().textContent?.trim()).toBe('');
      http.expectOne(SEARCH).flush({ items: [normalEntry('1', 'Heat')], total: 1, page: 0, size: 25 });
      await harness.fixture.whenStable();
      expect(status().getAttribute('aria-live')).toBe('polite');
      expect(status().textContent?.trim()).toBe('1 entry');
      await harness.navigateByUrl('/?q=zzz');
      expect(status().textContent?.trim()).toBe('1 entry'); // still the old text while loading
      await answer(page([]));
      expect(status().textContent?.trim()).toBe('No entries');
      await navigate('/', { items: [normalEntry('1', 'Heat')], total: 5, page: 0, size: 25 });
      expect(status().textContent?.trim()).toBe('5 entries');
    });

    it('says what an empty list means', async () => {
      await render(NORMAL_FIELDS, page([]));
      expect(el().querySelector('.empty')?.textContent).toContain('No entries yet.');
      await navigate('/?filter=watching');
      expect(el().querySelector('.empty')?.textContent).toContain('No series in progress.');
      await navigate('/?q=zzz');
      expect(el().querySelector('.empty')?.textContent).toContain('No entries match.');
    });

    it('shows a failed load', async () => {
      await render(NORMAL_FIELDS, page([]));
      await harness.navigateByUrl('/?filter=watched');
      http.expectOne(SEARCH).flush(null, { status: 500, statusText: 'Server Error' });
      await harness.fixture.whenStable();
      expect(el().querySelector('.error')?.textContent).toContain('Could not load the list.');
    });

    it('shows the errors of a rejected search', async () => {
      await render(NORMAL_FIELDS, page([]));
      await harness.navigateByUrl('/?filter=watched');
      http
        .expectOne(SEARCH)
        .flush({ errors: { 'sort[0].field': 'is not a known field' } }, { status: 400, statusText: 'Bad Request' });
      await harness.fixture.whenStable();
      expect(el().querySelector('.error')?.textContent).toContain('Sort 1 field is not a known field');
    });
  });
});
