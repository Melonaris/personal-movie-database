import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { PersonListItem } from '../../models/cast.model';
import { ACTORS_VIEW_STORAGE_KEY, PeoplePage, SEARCH_DELAY_MS } from './people.page';

const BROWSE = '/api/people/browse';

function item(id: string, name: string, entryCount = 1, extra: Partial<PersonListItem> = {}): PersonListItem {
  return { person: { id, name }, entryCount, ...extra };
}

function page(items: PersonListItem[], total = items.length, pageIndex = 0, size = 25) {
  return { items, total, page: pageIndex, size };
}

describe('PeoplePage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'people', component: PeoplePage },
          { path: 'people/:id', children: [] },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
    localStorage.clear();
    http.verify();
  });

  const el = () => harness.routeNativeElement as HTMLElement;
  const url = () => TestBed.inject(Router).url;
  const pending = () => http.expectOne((r) => r.url === BROWSE);

  /** Takes the one pending load and answers it. */
  async function answer(body: object = page([])): Promise<TestRequest> {
    await harness.fixture.whenStable(); // a click navigates first
    const req = pending();
    req.flush(body);
    await harness.fixture.whenStable();
    return req;
  }

  /** Opens the page at `to` and answers its first load. */
  async function render(body: object = page([]), to = '/people'): Promise<TestRequest> {
    harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(to);
    return answer(body);
  }

  const params = (req: TestRequest) =>
    Object.fromEntries(req.request.params.keys().map((k) => [k, req.request.params.get(k)]));
  const rows = () => [...el().querySelectorAll('.person-link')] as HTMLAnchorElement[];
  const count = () => el().querySelector('.count[role=status]')?.textContent?.trim();
  const empty = () => el().querySelector('.empty')?.textContent?.trim();
  const chip = () => el().querySelector('.no-picture') as HTMLButtonElement;
  const sortOption = (value: string) =>
    el().querySelector(`.sort [role=radio][data-value=${value}]`) as HTMLButtonElement;
  const viewOption = (value: string) =>
    el().querySelector(`.view-switch [role=radio][data-value=${value}]`) as HTMLButtonElement;
  const input = () => el().querySelector('.search-input') as HTMLInputElement;
  function type(text: string) {
    input().value = text;
    input().dispatchEvent(new Event('input'));
  }

  it('loads the first page by name with 25 actors, and shows rows with their count', async () => {
    const req = await render(
      page([item('1', 'Al Pacino', 12, { latest: { id: 'e', title: 'Heat', releaseDate: '1995-12-15' } }), item('2', 'Val Kilmer')], 214),
    );
    expect(req.request.method).toBe('GET');
    expect(params(req)).toEqual({ page: '0', size: '25' });
    expect(rows().map((r) => r.getAttribute('href'))).toEqual(['/people/1', '/people/2']);
    expect(el().querySelector('h2')?.textContent).toBe('Actors');
    expect(count()).toBe('214 actors');
    expect(el().querySelector('.count[role=status]')?.getAttribute('aria-live')).toBe('polite');
    expect(el().textContent).toContain('Latest: Heat (1995)');
    expect(el().textContent).toContain('12 entries');
    expect(el().textContent).toContain('1 entry');
    expect(el().querySelectorAll('.cards').length).toBe(0);
    expect(chip().getAttribute('aria-pressed')).toBe('false');
  });

  it('reads every parameter from the URL and sends it', async () => {
    const req = await render(
      page([item('1', 'Val Kilmer')], 60, 1, 50),
      '/people?q=kil&sort=entries&nopicture=1&page=2&size=50&view=cards',
    );
    expect(params(req)).toEqual({ q: 'kil', sort: 'entries', noPicture: 'true', page: '1', size: '50' });
    expect(el().querySelector('.cards')).not.toBeNull();
    expect(chip().getAttribute('aria-pressed')).toBe('true');
    expect(sortOption('entries').getAttribute('aria-checked')).toBe('true');
    expect(input().value).toBe('kil');
    expect(count()).toBe('60 actors without a picture');
    expect([...el().querySelectorAll('.person-link mark')].map((m) => m.textContent)).toEqual(['Kil']);
  });

  it('writes no defaults into the URL and goes back to the first page when the sort or the filter changes', async () => {
    await render(page([item('1', 'A')], 100, 2), '/people?page=3');
    sortOption('entries').click();
    let req = await answer();
    expect(url()).toBe('/people?sort=entries');
    expect(params(req)['page']).toBe('0');

    await harness.navigateByUrl('/people?sort=entries&page=2');
    await answer(page([item('1', 'A')], 100, 1));
    chip().click();
    req = await answer();
    expect(url()).toBe('/people?sort=entries&nopicture=1');
    expect(params(req)).toEqual({ sort: 'entries', noPicture: 'true', page: '0', size: '25' });

    sortOption('name').click();
    await answer();
    chip().click();
    await answer();
    expect(url()).toBe('/people');
  });

  it('filters by name after a pause, back on the first page, and the clear button removes the filter at once', async () => {
    await render(page([item('1', 'A')], 100, 1), '/people?page=2');
    vi.useFakeTimers();
    type('  Val ');
    vi.advanceTimersByTime(SEARCH_DELAY_MS - 1);
    http.expectNone((r) => r.url === BROWSE);
    vi.advanceTimersByTime(1);
    vi.useRealTimers();
    await harness.fixture.whenStable();
    let req = await answer(page([item('2', 'Val Kilmer')]));
    expect(url()).toBe('/people?q=Val');
    expect(params(req)).toEqual({ q: 'Val', page: '0', size: '25' });
    expect(input().value).toBe('  Val '); // the text as typed stays

    (el().querySelector('.clear-search') as HTMLButtonElement).click();
    req = await answer();
    expect(url()).toBe('/people');
    expect(params(req)).toEqual({ page: '0', size: '25' });
    expect(input().value).toBe('');
    expect(document.activeElement).toBe(input());
    expect(el().querySelector('.clear-search')).toBeNull();
  });

  it('Enter filters at once', async () => {
    await render();
    type('pacino');
    (el().querySelector('form.search-row') as HTMLFormElement).dispatchEvent(new Event('submit', { cancelable: true }));
    const req = await answer();
    expect(params(req)['q']).toBe('pacino');
  });

  it('says what is empty: a search, the filter, nothing at all', async () => {
    await render(page([]));
    expect(empty()).toBe('No actors yet. Add them to an entry from TMDB or by hand on the entry page.');
    expect(count()).toBe('0 actors');
    await harness.navigateByUrl('/people?nopicture=1');
    await answer();
    expect(empty()).toBe('Every actor has a picture.');
    expect(count()).toBe('0 actors without a picture');
    await harness.navigateByUrl('/people?q=zed&nopicture=1');
    await answer();
    expect(empty()).toBe('No actor matches "zed".');
    await harness.navigateByUrl('/people?q=zed');
    await answer(page([item('1', 'Zed')]));
    expect(empty()).toBeUndefined();
    expect(count()).toBe('1 actor');
  });

  it('the list / card switch changes the view without a request and is remembered', async () => {
    await render(page([item('1', 'A')]));
    viewOption('cards').click();
    await harness.fixture.whenStable();
    http.expectNone((r) => r.url === BROWSE);
    expect(url()).toBe('/people?view=cards');
    expect(el().querySelector('.cards')).not.toBeNull();
    expect(localStorage.getItem(ACTORS_VIEW_STORAGE_KEY)).toBe('cards');
    expect(el().querySelector('.person-link.card')).not.toBeNull();
  });

  it('a URL without a view takes the remembered one; a view in the URL wins and is remembered', async () => {
    localStorage.setItem(ACTORS_VIEW_STORAGE_KEY, 'cards');
    await render(page([item('1', 'A')]));
    await harness.fixture.whenStable();
    expect(url()).toBe('/people?view=cards');
    expect(el().querySelector('.cards')).not.toBeNull();
    await harness.navigateByUrl('/people?view=list');
    await harness.fixture.whenStable();
    expect(localStorage.getItem(ACTORS_VIEW_STORAGE_KEY)).toBe('list');
    expect(el().querySelector('.rows')).not.toBeNull();
  });

  it('a storage that cannot be read or written changes nothing', async () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('blocked');
    });
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new Error('blocked');
    });
    await render(page([item('1', 'A')]));
    viewOption('cards').click();
    await harness.fixture.whenStable();
    expect(url()).toBe('/people?view=cards');
  });

  it('pages with the paginator and keeps the size in the URL', async () => {
    await render(page([item('1', 'A')], 120));
    (el().querySelector('.mat-mdc-paginator-navigation-next') as HTMLButtonElement).click();
    const req = await answer(page([item('2', 'B')], 120, 1));
    expect(url()).toBe('/people?page=2');
    expect(params(req)['page']).toBe('1');
    expect(el().querySelector('.mat-mdc-paginator-range-label')?.textContent?.trim()).toBe('26 – 50 of 120');
  });

  it('a page past the last one goes to the last page that exists', async () => {
    await render(page([], 30, 5), '/people?page=6');
    const req = await answer(page([item('1', 'A')], 30, 1));
    expect(url()).toBe('/people?page=2');
    expect(params(req)['page']).toBe('1');
    expect(rows().length).toBe(1);
  });

  it('a failed load says so', async () => {
    harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/people');
    pending().flush(null, { status: 500, statusText: 'Server Error' });
    await harness.fixture.whenStable();
    expect(el().querySelector('.error[role=alert]')?.textContent).toContain('Could not load the actors.');
  });

  it('shows the last request when an earlier answer arrives later', async () => {
    await render();
    await harness.navigateByUrl('/people?sort=entries');
    await harness.navigateByUrl('/people?nopicture=1');
    const [first, second] = http.match((r) => r.url === BROWSE);
    expect(first.cancelled).toBe(true);
    second.flush(page([item('2', 'Second')]));
    await harness.fixture.whenStable();
    expect(rows().map((r) => r.textContent?.trim())).toEqual([expect.stringContaining('Second')]);
  });
});
