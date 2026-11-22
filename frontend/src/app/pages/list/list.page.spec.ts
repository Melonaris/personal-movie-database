import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { FULL_BUILD } from '../../testing/build-variant';
import { FULL_FIELDS, NORMAL_FIELDS, fullEntry, normalEntry, page } from '../../testing/test-entries';
import { ListPage, TYPING_DELAY_MS } from './list.page';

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
    expect(el().textContent).toContain('Movie · 1995 · Watched');
  });

  it.runIf(FULL_BUILD)('full mode marks hidden entries with the icon and offers the hidden filter', async () => {
    await render(FULL_FIELDS, page([fullEntry('1', 'Heat', false), fullEntry('2', 'Secret', true)]));
    const rows = [...el().querySelectorAll('.entry-row')];
    expect(rows[0].querySelector('.hidden-icon')).toBeNull();
    expect(rows[1].querySelector('.hidden-icon')).not.toBeNull();

    (el().querySelector('.hidden-filter [role=switch]') as HTMLButtonElement).click();
    let req = http.expectOne(SEARCH);
    expect(req.request.body.filter).toEqual({ op: 'AND', children: [{ field: 'hidden', cmp: 'EQ', value: true }] });
    expect(req.request.body.page).toBe(0);
    req.flush(page([fullEntry('2', 'Secret', true)]));
    await harness.fixture.whenStable();
    // the filter stays on through other changes, and off again leaves the condition out
    await harness.navigateByUrl('/?filter=watched');
    req = http.expectOne(SEARCH);
    expect(req.request.body.filter.children).toEqual([
      { field: 'status', cmp: 'EQ', value: 'WATCHED' },
      { field: 'hidden', cmp: 'EQ', value: true },
    ]);
    req.flush(page([]));
    await harness.fixture.whenStable();
    (el().querySelector('.hidden-filter [role=switch]') as HTMLButtonElement).click();
    req = http.expectOne(SEARCH);
    expect(req.request.body.filter).toEqual({ op: 'AND', children: [{ field: 'status', cmp: 'EQ', value: 'WATCHED' }] });
    req.flush(page([]));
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

    it('there is no "Status needs input" quick filter', async () => {
      await render(NORMAL_FIELDS, page([]));
      const labels = [...el().querySelectorAll('mat-button-toggle[data-filter]')].map((b) => b.textContent?.trim());
      expect(labels).toEqual(['All', 'Watchlist', 'Watched', 'Currently watching']);
    });

    it('the quick filter buttons navigate', async () => {
      await render(NORMAL_FIELDS, page([]));
      (el().querySelector('[data-filter=watched] button') as HTMLButtonElement).click();
      await harness.fixture.whenStable();
      const req = await answer();
      expect(url()).toBe('/?filter=watched');
      expect(req.request.body.filter.children).toEqual([{ field: 'status', cmp: 'EQ', value: 'WATCHED' }]);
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
    it('offers the presets and every sortable field', async () => {
      await render(NORMAL_FIELDS, page([]));
      const select = el().querySelector('.sort-select') as HTMLElement;
      select.click();
      await harness.fixture.whenStable();
      const options = [...document.querySelectorAll('mat-option')].map((o) => o.textContent?.trim());
      expect(options).toEqual(
        expect.arrayContaining([
          'Title (A–Z)',
          'Recently added',
          'Recently changed',
          'Release date (newest first)',
          'Recently started',
          'Release date',
        ]),
      );
    });

    it('a preset sorts by its key', async () => {
      await render(NORMAL_FIELDS, page([]));
      for (const [key, sort] of [
        ['added', { field: 'createdAt', dir: 'DESC' }],
        ['changed', { field: 'updatedAt', dir: 'DESC' }],
        ['release', { field: 'releaseDate', dir: 'DESC' }],
        ['started', { field: 'watchStarted', dir: 'DESC' }],
      ] as const) {
        component().setSortChoice(key);
        await harness.fixture.whenStable();
        const req = await answer();
        expect(req.request.body.sort).toEqual([sort]);
        expect(url()).toBe(`/?sort=${key}`);
      }
    });

    it('a field sort starts ascending and the toggle flips it', async () => {
      await render(NORMAL_FIELDS, page([]));
      component().setSortChoice('field:releaseDate');
      await harness.fixture.whenStable();
      let req = await answer();
      expect(req.request.body.sort).toEqual([{ field: 'releaseDate', dir: 'ASC' }]);
      expect(url()).toBe('/?sort=releaseDate.asc');
      expect(el().querySelector('.sort-dir')).not.toBeNull();
      component().setSortDir('DESC');
      await harness.fixture.whenStable();
      req = await answer();
      expect(req.request.body.sort).toEqual([{ field: 'releaseDate', dir: 'DESC' }]);
      expect(url()).toBe('/?sort=releaseDate.desc');
      component().setSortChoice('title');
      await harness.fixture.whenStable();
      await answer();
      expect(el().querySelector('.sort-dir')).toBeNull();
    });

    it('Currently watching sorts by the start day, a picked sort is kept when the filter changes', async () => {
      await render(NORMAL_FIELDS, page([]));
      component().setFilter('watching');
      await harness.fixture.whenStable();
      let req = await answer();
      expect(req.request.body.sort).toEqual([{ field: 'watchStarted', dir: 'DESC' }]);
      expect(url()).toBe('/?filter=watching');
      component().setSortChoice('title');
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
      expect(url()).toBe('/?filter=watching&sort=title');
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
      component()['titleEntered']();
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
  });

  describe('progress line and needs-input badge', () => {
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

    it('a series being watched shows its progress line', async () => {
      await render(NORMAL_FIELDS, page([series('e1', 'Lost', 'IN_PROGRESS'), normalEntry('e2', 'Heat')]), '/?filter=watching');
      http
        .expectOne('/api/continue-watching')
        .flush([{ entry: series('e1', 'Lost', 'IN_PROGRESS'), watchthrough: running }]);
      await harness.fixture.whenStable();
      expect(row('e1').querySelector('.progress')?.textContent).toContain('Watching · S1E6 of 9 · 13/24 episodes');
      expect(row('e2').querySelector('.progress')).toBeNull();
    });

    it('asks for the progress only when the page has a series being watched', async () => {
      await render(NORMAL_FIELDS, page([series('e1', 'Lost', 'FINISHED'), normalEntry('e2', 'Heat')]));
      http.expectNone('/api/continue-watching');
      expect(el().querySelector('.progress')).toBeNull();
    });

    it('a series without a running watchthrough in the answer still says it is being watched', async () => {
      await render(NORMAL_FIELDS, page([series('e1', 'Lost', 'IN_PROGRESS')]));
      http.expectOne('/api/continue-watching').flush([]);
      await harness.fixture.whenStable();
      expect(row('e1').querySelector('.progress')?.textContent?.trim()).toBe('Watching');
    });

    it('a failing continue-watching request only leaves the progress out', async () => {
      await render(NORMAL_FIELDS, page([series('e1', 'Lost', 'IN_PROGRESS')]));
      http.expectOne('/api/continue-watching').flush(null, { status: 500, statusText: 'Server Error' });
      await harness.fixture.whenStable();
      expect(row('e1')).not.toBeNull();
      expect(row('e1').querySelector('.progress')?.textContent?.trim()).toBe('Watching');
      expect(el().querySelector('.error')).toBeNull();
    });

    it('an entry with a missing field that needs input gets the badge; one with only other missing fields does not', async () => {
      // description MISSING and needs input = a task; poster and last watched MISSING but never a task
      const task = normalEntry('e1', 'Heat');
      const noTask = {
        ...normalEntry('e2', 'Ronin'),
        fieldStates: { ...normalEntry('e2', 'Ronin').fieldStates, description: 'KNOWN' as const },
      };
      await render(NORMAL_FIELDS, page([task, noTask]));
      expect(row('e1').querySelector('.needs-input')?.textContent).toContain('Needs input');
      expect(row('e2').querySelector('.needs-input')).toBeNull();
      expect(row('e2').textContent).not.toContain('Needs input');
    });
  });

  describe('empty list and errors', () => {
    it('says what an empty list means', async () => {
      await render(NORMAL_FIELDS, page([]));
      expect(el().querySelector('.empty')?.textContent).toContain('Nothing here yet.');
      await navigate('/?filter=watching');
      expect(el().querySelector('.empty')?.textContent).toContain('Nothing in progress. Start a series on its page.');
      await navigate('/?q=zzz');
      expect(el().querySelector('.empty')?.textContent).toContain('Nothing matches.');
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
