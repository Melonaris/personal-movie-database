import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { GenreListItem } from '../../models/genre.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { GenresPage, SEARCH_DELAY_MS } from './genres.page';

const BROWSE = '/api/genres/browse';

function genre(id: string, name: string, entryCount = 1, extra: Record<string, unknown> = {}): GenreListItem {
  return { genre: { id, name, ...extra }, entryCount } as GenreListItem;
}

describe('GenresPage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'genres', component: GenresPage }]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    document.querySelectorAll('.cdk-overlay-container').forEach((c) => (c.innerHTML = ''));
    http.verify();
  });

  const el = () => harness.routeNativeElement as HTMLElement;
  const url = () => TestBed.inject(Router).url;
  const pending = () => http.expectOne((r) => r.url === BROWSE);
  const cards = () => [...el().querySelectorAll('.genre')] as HTMLElement[];
  const names = () => cards().map((c) => c.querySelector('.name')?.textContent?.trim());
  const count = () => el().querySelector('.page-count[role=status]')?.textContent?.trim();
  const empty = () => el().querySelector('.empty')?.textContent?.trim();
  /** The Sort dropdown: its shown text, and picking one of its options by label. */
  const sortText = () => el().querySelector('.sort-select .mat-mdc-select-value-text')?.textContent?.trim();
  const pickSort = async (label: string) => {
    (el().querySelector('.sort-select') as HTMLElement).click();
    await harness.fixture.whenStable();
    [...document.querySelectorAll<HTMLElement>('mat-option')].find((o) => o.textContent?.trim() === label)!.click();
    await harness.fixture.whenStable();
  };
  const input = () => el().querySelector('.search-input') as HTMLInputElement;
  const params = (req: TestRequest) =>
    Object.fromEntries(req.request.params.keys().map((k) => [k, req.request.params.get(k)]));

  /** Takes the one pending load and answers it. */
  async function answer(body: GenreListItem[] = []): Promise<TestRequest> {
    await harness.fixture.whenStable();
    const req = pending();
    req.flush(body);
    await harness.fixture.whenStable();
    return req;
  }

  /** Opens the page at `to` and answers its first load. */
  async function render(body: GenreListItem[] = [], to = '/genres'): Promise<TestRequest> {
    harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(to);
    return answer(body);
  }

  function type(text: string) {
    input().value = text;
    input().dispatchEvent(new Event('input'));
  }

  it('loads the genres with no parameters and lists them as cards, with the count', async () => {
    const req = await render([genre('1', 'Action', 1), genre('2', 'Drama', 12)]);
    expect(req.request.method).toBe('GET');
    expect(params(req)).toEqual({});
    expect(names()).toEqual(['Action', 'Drama']);
    expect(cards()[1].querySelector('.count')?.textContent?.trim()).toBe('12 entries');
    expect(count()).toBe('2 genres');
    expect(sortText()).toBe('By name');
  });

  it('says 1 genre and 1 entry for one of each', async () => {
    await render([genre('1', 'Action', 1)]);
    expect(count()).toBe('1 genre');
    expect(cards()[0].querySelector('.count')?.textContent?.trim()).toBe('1 entry');
  });

  it('each card links to the library filtered by its genre (the entry page chips link)', async () => {
    await render([genre('1', 'Drama', 2)]);
    const link = el().querySelector('.genre-link') as HTMLAnchorElement;
    expect(link.getAttribute('href')).toContain('adv=');
    expect(decodeURIComponent(link.getAttribute('href') ?? '')).toContain('"field":"genre"');
    expect(decodeURIComponent(link.getAttribute('href') ?? '')).toContain('"Drama"');
  });

  it('the sort dropdown puts the most used first in the URL and asks the server for it', async () => {
    await render([genre('1', 'Action', 1)]);
    await pickSort('Most entries');
    const req = await answer([genre('2', 'Drama', 3), genre('1', 'Action', 1)]);
    expect(url()).toBe('/genres?sort=entries');
    expect(params(req)).toEqual({ sort: 'entries' });
    expect(names()).toEqual(['Drama', 'Action']);
  });

  it('filters by name as the user types (after the debounce), keeps the text and says what matches', async () => {
    await render([genre('1', 'Action'), genre('2', 'Drama')]);
    vi.useFakeTimers();
    type('dra');
    vi.advanceTimersByTime(SEARCH_DELAY_MS - 1);
    http.expectNone((r) => r.url === BROWSE);
    vi.advanceTimersByTime(1);
    vi.useRealTimers();
    const req = await answer([genre('2', 'Drama', 3)]);
    expect(params(req)).toEqual({ q: 'dra' });
    expect(url()).toBe('/genres?q=dra');
    expect(input().value).toBe('dra');
    expect(names()).toEqual(['Drama']);
    expect(count()).toBe('1 genre');
  });

  it('says No genre matches when the search finds none, and No genres yet. when there are none', async () => {
    await render([], '/genres?q=zzz');
    expect(empty()).toBe('No genre matches "zzz".');
    expect(count()).toBe('0 genres');
  });

  it('says No genres yet. when the list is empty', async () => {
    await render([]);
    expect(empty()).toBe('No genres yet.');
  });

  it.runIf(!FULL_BUILD)('the normal build has no menu: no ⋮ button and the browser keeps its own menu', async () => {
    await render([genre('1', 'Drama', 2)]);
    expect(el().querySelector('.more')).toBeNull();
    const card = el().querySelector('.genre') as HTMLElement;
    const event = new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: 5, clientY: 5 });
    card.dispatchEvent(event);
    expect(event.defaultPrevented).toBe(false);
  });

  it.runIf(FULL_BUILD)('the full build offers Hide genre on a card and saves it without reloading the page', async () => {
    await render([genre('1', 'Drama', 2, { hidden: false })]);
    (el().querySelector('.more') as HTMLButtonElement).click();
    await harness.fixture.whenStable();
    const item = [...document.querySelectorAll('.genre-menu button[mat-menu-item]')].find(
      (b) => b.textContent?.trim() === 'Hide genre',
    ) as HTMLButtonElement;
    expect(item).toBeTruthy();
    item.click();
    const save = http.expectOne('/api/genres/1');
    expect(save.request.method).toBe('PATCH');
    expect(save.request.body).toEqual({ hidden: true });
    save.flush({});
    await harness.fixture.whenStable();
    // no new list request: the card changed in place, and it shows its mark
    http.expectNone((r) => r.url === BROWSE);
    expect(el().querySelector('.genre .shade')).not.toBeNull();
    expect(names()).toEqual(['Drama']);
  });
});
