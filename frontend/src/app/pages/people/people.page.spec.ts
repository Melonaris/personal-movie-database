import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatSnackBar } from '@angular/material/snack-bar';
import { PersonListItem } from '../../models/cast.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { ACTORS_VIEW_STORAGE_KEY, LEAVE_MS, MESSAGE_MS, PeoplePage, SEARCH_DELAY_MS } from './people.page';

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
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
    localStorage.clear();
    document.querySelectorAll(".cdk-overlay-container").forEach((c) => (c.innerHTML = ""));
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
    expect(el().querySelector('.person.card')).not.toBeNull();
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

  // --- the context menu, the picture dialog and Undo (22.4) ------------------------------------------------------

  describe('the context menu', () => {
    const val = (pictureUrl?: string) =>
      item('p1', 'Val Kilmer', 3, {
        person: { id: 'p1', name: 'Val Kilmer', tmdbProfilePath: '/v.jpg', ...(pictureUrl ? { pictureUrl } : {}) },
      });
    const more = (id = 'p1') => el().querySelector(`.person[data-id="${id}"] .more`) as HTMLButtonElement;
    const menu = () => document.querySelector('.person-menu') as HTMLElement | null;
    const menuItems = () => [...document.querySelectorAll('.person-menu .mat-mdc-menu-item')] as HTMLButtonElement[];
    const menuTexts = () => menuItems().map((b) => b.textContent?.trim());
    const dialog = () => document.querySelector('.cdk-overlay-container [role=dialog]') as HTMLElement | null;
    const inDialog = <T extends Element>(selector: string) =>
      document.querySelector(`.cdk-overlay-container ${selector}`) as T | null;
    const snack = () => document.querySelector('.mat-mdc-simple-snack-bar .mat-mdc-snack-bar-label')?.textContent?.trim();
    const undoButton = () => document.querySelector('.mat-mdc-snack-bar-action') as HTMLButtonElement | null;
    const picture = (method: string) => http.expectOne((r) => r.url === '/api/people/p1/picture' && r.method === method);

    async function settle() {
      await harness.fixture.whenStable();
      await new Promise((resolve) => setTimeout(resolve));
      await harness.fixture.whenStable();
    }

    async function openMenu(id = 'p1') {
      more(id).click();
      await settle();
    }

    it('without a picture: the name as a header and Set picture…; no Open actor, no Remove', async () => {
      await render(page([val()]));
      await openMenu();
      expect(menu()).not.toBeNull();
      expect(document.querySelector('.person-menu .menu-header')?.textContent).toBe('Val Kilmer');
      expect(document.querySelector('.person-menu .menu-header')?.getAttribute('aria-hidden')).toBe('true');
      expect(menuTexts()).toEqual(['Set picture…']);
      expect(more().getAttribute('aria-expanded')).toBe('true');
      expect(document.body.textContent).not.toContain('Open actor');
    });

    it('with a picture: Change picture… and Remove picture', async () => {
      await render(page([val('https://example.org/v.jpg')]));
      await openMenu();
      expect(menuTexts()).toEqual(['Change picture…', 'Remove picture']);
    });

    it('a picture left empty (step 25): Ask for a picture again clears the mark, with Undo', async () => {
      const marked = item('p1', 'Val Kilmer', 3, { person: { id: 'p1', name: 'Val Kilmer', pictureUnknown: true } });
      await render(page([marked]));
      expect(el().querySelector('.person[data-id="p1"] .unknown')?.textContent).toBe('Picture left empty');
      await openMenu();
      expect(menuTexts()).toEqual(['Set picture…', 'Ask for a picture again']);
      menuItems()[1].click();
      http
        .expectOne((r) => r.url === '/api/people/p1/picture-unknown' && r.method === 'DELETE')
        .flush(null, { status: 204, statusText: 'No Content' });
      await settle();
      expect(snack()).toBe('Val Kilmer needs a picture again.');
      await answer(page([val()]));
      expect(el().querySelector('.unknown')).toBeNull();
      undoButton()!.click();
      http
        .expectOne((r) => r.url === '/api/people/p1/picture-unknown' && r.method === 'PUT')
        .flush(null, { status: 204, statusText: 'No Content' });
      await answer(page([marked]));
    });

    it('a right-click on the row opens it too', async () => {
      await render(page([val()]));
      el()
        .querySelector('.person-link')!
        .dispatchEvent(new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: 40, clientY: 50 }));
      await settle();
      expect(menuTexts()).toEqual(['Set picture…']);
    });

    it('Escape closes it and the focus goes back to the ⋮ button', async () => {
      await render(page([val()]));
      await openMenu();
      menuItems()[0].dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', keyCode: 27, bubbles: true }));
      await settle();
      expect(document.activeElement).toBe(more());
      expect(more().getAttribute('aria-expanded')).toBe('false');
    });

    it("Set picture… with TMDB's photo: saved, the message with Undo, the page loads again; Undo removes it", async () => {
      await render(page([val()]));
      await openMenu();
      menuItems()[0].click();
      await settle();
      expect(dialog()?.getAttribute('aria-label')).toBe('Picture of Val Kilmer');
      inDialog<HTMLButtonElement>('button.use-tmdb')!.click();
      const put = picture('PUT');
      expect(put.request.body).toEqual({ pictureUrl: 'https://image.tmdb.org/t/p/w185/v.jpg' });
      put.flush({ id: 'p1', name: 'Val Kilmer', pictureUrl: 'https://image.tmdb.org/t/p/w185/v.jpg' });
      await settle();
      expect(snack()).toBe('Picture of Val Kilmer saved');
      await answer(page([val('https://image.tmdb.org/t/p/w185/v.jpg')]));
      await settle();
      expect(dialog()).toBeNull();
      expect(document.activeElement).toBe(more());

      undoButton()!.click();
      picture('DELETE').flush(null);
      await answer(page([val()]));
    });

    it('an own URL that breaks the rule, and a 404, stay in the dialog; the list does not change', async () => {
      await render(page([val()]));
      await openMenu();
      menuItems()[0].click();
      await settle();
      const input = inDialog<HTMLInputElement>('.editor input')!;
      input.value = 'ftp://example.org/v.jpg';
      input.dispatchEvent(new Event('input'));
      inDialog<HTMLButtonElement>('button.save')!.click();
      await settle();
      expect(inDialog('.form-error')?.textContent).toContain('http or https');
      http.expectNone((r) => r.url === '/api/people/p1/picture');

      input.value = 'https://example.org/v.jpg';
      input.dispatchEvent(new Event('input'));
      inDialog<HTMLButtonElement>('button.save')!.click();
      picture('PUT').flush(null, { status: 404, statusText: 'Not Found' });
      await settle();
      expect(dialog()).not.toBeNull();
      expect(inDialog('.form-error')?.textContent).toBeTruthy();
      http.expectNone((r) => r.url === BROWSE);
      expect(snack()).toBeUndefined();
    });

    it('Keep empty closes the dialog without a change; the focus goes back to the ⋮ button', async () => {
      await render(page([val()]));
      await openMenu();
      menuItems()[0].click();
      await settle();
      inDialog<HTMLButtonElement>('button.close')!.click();
      await settle();
      expect(dialog()).toBeNull();
      http.expectNone((r) => r.url.startsWith('/api/people/p1'));
      expect(document.activeElement).toBe(more());
    });

    it('Remove picture: removed at once, the message with Undo; Undo puts the previous URL back', async () => {
      await render(page([val('https://example.org/v.jpg')]));
      const open = vi.spyOn(TestBed.inject(MatSnackBar), 'open');
      await openMenu();
      menuItems()[1].click();
      picture('DELETE').flush(null);
      await settle();
      expect(snack()).toBe('Picture of Val Kilmer removed');
      // 15 seconds, so a keyboard user can reach Undo (review R122)
      expect(MESSAGE_MS).toBe(15_000);
      expect(open).toHaveBeenCalledWith('Picture of Val Kilmer removed', 'Undo', { duration: MESSAGE_MS, politeness: 'polite' });
      await answer(page([val()]));
      undoButton()!.click();
      const put = picture('PUT');
      expect(put.request.body).toEqual({ pictureUrl: 'https://example.org/v.jpg' });
      put.flush({});
      await answer(page([val('https://example.org/v.jpg')]));
    });

    it('under No picture yet a row that got a picture slides out, the message says so, the focus goes to the search', async () => {
      await render(page([val(), item('p2', 'Other')]), '/people?nopicture=1');
      await openMenu();
      menuItems()[0].click();
      await settle();
      vi.useFakeTimers();
      inDialog<HTMLButtonElement>('button.use-tmdb')!.click();
      picture('PUT').flush({});
      harness.fixture.detectChanges();
      expect(el().querySelector('li.leaving-row .person[data-id="p1"]')).not.toBeNull();
      vi.advanceTimersByTime(LEAVE_MS - 1);
      http.expectNone((r) => r.url === BROWSE);
      vi.advanceTimersByTime(1);
      vi.useRealTimers();
      await settle();
      expect(snack()).toBe('Picture of Val Kilmer saved. It left the No picture yet list.');
      await answer(page([item('p2', 'Other')]));
      expect(el().querySelector('.person[data-id="p1"]')).toBeNull();
      expect(document.activeElement).toBe(input());
    });

    it.runIf(!FULL_BUILD)('the normal build has no further item, even for full-mode data', async () => {
      await render(page([{ ...val(), person: { ...val().person, hidden: false } } as PersonListItem]));
      await openMenu();
      expect(menuTexts()).toEqual(['Set picture…']);
      expect(document.querySelector('[role=menuitemcheckbox]')).toBeNull();
    });

    it.runIf(FULL_BUILD)('the full build: the Hidden checkbox item hides the actor and the page loads again', async () => {
      const full = { ...val(), person: { ...val().person, hidden: false }, hasHiddenEntries: false } as PersonListItem;
      await render(page([full]));
      await openMenu();
      const hide = document.querySelector('.person-menu [role=menuitemcheckbox]') as HTMLButtonElement;
      expect(hide.textContent?.trim()).toBe('Hidden');
      expect(hide.getAttribute('aria-checked')).toBe('false');
      hide.click();
      const patch = http.expectOne((r) => r.url === '/api/people/p1' && r.method === 'PATCH');
      expect(patch.request.body).toEqual({ hidden: true });
      patch.flush({});
      await answer(page([{ ...full, person: { ...full.person, hidden: true } } as PersonListItem]));
    });
  });

  describe('the full-build marks and Only hidden', () => {
    const fullItem = (id: string, name: string, hidden: boolean, hasHiddenEntries: boolean) =>
      ({ person: { id, name, hidden }, entryCount: 2, hasHiddenEntries }) as PersonListItem;
    const onlyHidden = () => el().querySelector('app-people-list-options button') as HTMLButtonElement | null;

    it.runIf(!FULL_BUILD)('the normal build shows no mark and no Only hidden, even for full-mode data', async () => {
      await render(page([fullItem('1', 'A', true, true)]));
      expect(el().querySelector('app-person-mark svg')).toBeNull();
      expect(onlyHidden()).toBeNull();
      expect(el().textContent).not.toMatch(/hidden/i);
    });

    it.runIf(FULL_BUILD)('marks hidden actors amber and actors with hidden entries muted, after the name', async () => {
      await render(
        page([fullItem('1', 'A', true, false), fullItem('2', 'B', false, true), fullItem('3', 'C', false, false)]),
      );
      const tone = (id: string) =>
        el().querySelector(`.person[data-id="${id}"] .name app-person-mark svg`)?.getAttribute('data-tone') ?? null;
      expect([tone('1'), tone('2'), tone('3')]).toEqual(['amber', 'muted', null]);
    });

    it.runIf(FULL_BUILD)('Only hidden: hidden=1 in the URL, hidden=true in the request, its count and empty texts', async () => {
      await render(page([fullItem('1', 'A', true, false)], 7));
      onlyHidden()!.click();
      let req = await answer(page([fullItem('1', 'A', true, false)], 7));
      expect(url()).toBe('/people?hidden=1');
      expect(params(req)).toEqual({ hidden: 'true', page: '0', size: '25' });
      expect(onlyHidden()!.getAttribute('aria-pressed')).toBe('true');
      expect(count()).toBe('7 hidden actors');

      chip().click();
      req = await answer(page([], 0));
      expect(url()).toBe('/people?hidden=1&nopicture=1');
      expect(params(req)).toEqual({ hidden: 'true', noPicture: 'true', page: '0', size: '25' });
      expect(count()).toBe('0 hidden actors without a picture');
      expect(empty()).toBe('Every hidden actor has a picture.');

      await harness.navigateByUrl('/people?hidden=1&q=zed');
      await answer(page([], 0));
      expect(empty()).toBe('No hidden actor matches "zed".');
      await harness.navigateByUrl('/people?hidden=1');
      await answer(page([], 0));
      expect(empty()).toBe('No hidden actors.');
      expect(onlyHidden()).not.toBeNull(); // it stays while on

      onlyHidden()!.click();
      req = await answer(page([fullItem('1', 'A', true, false)]));
      expect(url()).toBe('/people');
      expect(params(req)).toEqual({ page: '0', size: '25' });
    });

    it.runIf(FULL_BUILD)('turning Only hidden off goes back to the first page', async () => {
      await render(page([fullItem('1', 'A', true, false)], 60, 1), '/people?hidden=1&page=2');
      onlyHidden()!.click();
      const req = await answer();
      expect(params(req)['page']).toBe('0');
    });
  });
});
