import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { CompanyListItem } from '../../models/company.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { SEARCH_DELAY_MS, StudiosNetworksPage } from './studios-networks.page';

const STUDIOS = '/api/studios/browse';
const NETWORKS = '/api/networks/browse';

function company(id: string, name: string, entryCount = 1, extra: Record<string, unknown> = {}): CompanyListItem {
  return { label: { id, name, ...extra }, entryCount } as CompanyListItem;
}

describe('StudiosNetworksPage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'studios', component: StudiosNetworksPage }]),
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
  const pending = (path = STUDIOS) => http.expectOne((r) => r.url === path);
  const cards = () => [...el().querySelectorAll('.company')] as HTMLElement[];
  const names = () => cards().map((c) => c.querySelector('.name')?.textContent?.trim());
  const count = () => el().querySelector('.page-count[role=status]')?.textContent?.trim();
  const empty = () => el().querySelector('.empty')?.textContent?.trim();
  const heading = () => el().querySelector('h2')?.textContent?.trim();
  const sortText = () => el().querySelector('.sort-select .mat-mdc-select-value-text')?.textContent?.trim();
  const pickSort = async (label: string) => {
    (el().querySelector('.sort-select') as HTMLElement).click();
    await harness.fixture.whenStable();
    [...document.querySelectorAll<HTMLElement>('mat-option')].find((o) => o.textContent?.trim() === label)!.click();
    await harness.fixture.whenStable();
  };
  const kindText = () => el().querySelector('.kind-select .mat-mdc-select-value-text')?.textContent?.trim();
  const pickKind = async (label: string) => {
    (el().querySelector('.kind-select') as HTMLElement).click();
    await harness.fixture.whenStable();
    [...document.querySelectorAll<HTMLElement>('mat-option')].find((o) => o.textContent?.trim() === label)!.click();
    await harness.fixture.whenStable();
  };
  const input = () => el().querySelector('.search-input') as HTMLInputElement;
  const params = (req: TestRequest) =>
    Object.fromEntries(req.request.params.keys().map((k) => [k, req.request.params.get(k)]));

  /** Takes the one pending load of the endpoint and answers it. */
  async function answer(body: CompanyListItem[] = [], path = STUDIOS): Promise<TestRequest> {
    await harness.fixture.whenStable();
    const req = pending(path);
    req.flush(body);
    await harness.fixture.whenStable();
    return req;
  }

  /** Opens the page at `to` and answers its first load. */
  async function render(body: CompanyListItem[] = [], to = '/studios', path = STUDIOS): Promise<TestRequest> {
    harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(to);
    return answer(body, path);
  }

  function type(text: string) {
    input().value = text;
    input().dispatchEvent(new Event('input'));
  }

  it('loads the studios with no parameters and lists them as cards, with the count', async () => {
    const req = await render([company('1', 'A24', 1), company('2', 'Neon', 12)]);
    expect(req.request.method).toBe('GET');
    expect(params(req)).toEqual({});
    expect(heading()).toBe('Studios & Networks');
    expect(names()).toEqual(['A24', 'Neon']);
    expect(cards()[1].querySelector('.count')?.textContent?.trim()).toBe('12 entries');
    expect(count()).toBe('2 studios');
    expect(sortText()).toBe('By name');
    expect(kindText()).toBe('Studios');
  });

  it('says 1 studio and 1 entry for one of each', async () => {
    await render([company('1', 'A24', 1)]);
    expect(count()).toBe('1 studio');
    expect(cards()[0].querySelector('.count')?.textContent?.trim()).toBe('1 entry');
  });

  it('each card links to the library filtered by its studio', async () => {
    await render([company('1', 'A24', 2)]);
    const link = el().querySelector('.company-link') as HTMLAnchorElement;
    const href = decodeURIComponent(link.getAttribute('href') ?? '');
    expect(href).toContain('"field":"studio"');
    expect(href).toContain('"A24"');
  });

  it('the Networks option loads the networks from their endpoint, keeps the URL state and links by network', async () => {
    await render([company('1', 'A24', 1)]);
    await pickKind('Networks');
    // nothing of the studios stays while the networks load
    expect(names()).toEqual([]);
    const req = await answer([company('9', 'HBO', 4)], NETWORKS);
    expect(params(req)).toEqual({});
    expect(url()).toBe('/studios?kind=networks');
    expect(names()).toEqual(['HBO']);
    expect(count()).toBe('1 network');
    const href = decodeURIComponent((el().querySelector('.company-link') as HTMLAnchorElement).getAttribute('href') ?? '');
    expect(href).toContain('"field":"network"');
    // and back: the default kind is not written
    await pickKind('Studios');
    await answer([company('1', 'A24', 1)]);
    expect(url()).toBe('/studios');
  });

  it('opens on the networks from the URL, with its text and sort', async () => {
    const req = await render([company('9', 'HBO', 4)], '/studios?kind=networks&q=hb&sort=entries', NETWORKS);
    expect(params(req)).toEqual({ q: 'hb', sort: 'entries' });
    expect(input().value).toBe('hb');
    expect(sortText()).toBe('Most entries');
    expect(kindText()).toBe('Networks');
    expect(count()).toBe('1 network');
  });

  it('switching the kind keeps the name text and the sort', async () => {
    await render([company('1', 'A24', 1)], '/studios?q=a&sort=entries');
    await pickKind('Networks');
    const req = await answer([], NETWORKS);
    expect(params(req)).toEqual({ q: 'a', sort: 'entries' });
    expect(url()).toBe('/studios?kind=networks&q=a&sort=entries');
    expect(empty()).toBe('No network matches "a".');
  });

  it('the sort dropdown puts the most used first in the URL and asks the server for it', async () => {
    await render([company('1', 'A24', 1)]);
    await pickSort('Most entries');
    const req = await answer([company('2', 'Neon', 3), company('1', 'A24', 1)]);
    expect(url()).toBe('/studios?sort=entries');
    expect(params(req)).toEqual({ sort: 'entries' });
    expect(names()).toEqual(['Neon', 'A24']);
  });

  it('filters by name as the user types (after the debounce), keeps the text and says what matches', async () => {
    await render([company('1', 'A24'), company('2', 'Neon')]);
    vi.useFakeTimers();
    type('neo');
    vi.advanceTimersByTime(SEARCH_DELAY_MS - 1);
    http.expectNone((r) => r.url === STUDIOS);
    vi.advanceTimersByTime(1);
    vi.useRealTimers();
    const req = await answer([company('2', 'Neon', 3)]);
    expect(params(req)).toEqual({ q: 'neo' });
    expect(url()).toBe('/studios?q=neo');
    expect(input().value).toBe('neo');
    expect(names()).toEqual(['Neon']);
    expect(count()).toBe('1 studio');
  });

  it('says No studio matches when the search finds none, and No studios yet. when there are none', async () => {
    await render([], '/studios?q=zzz');
    expect(empty()).toBe('No studio matches "zzz".');
    expect(count()).toBe('0 studios');
  });

  it('says No studios yet. / No networks yet. when the list is empty', async () => {
    await render([]);
    expect(empty()).toBe('No studios yet.');
    await pickKind('Networks');
    await answer([], NETWORKS);
    expect(empty()).toBe('No networks yet.');
  });

  it('shows an error when the list cannot be loaded', async () => {
    harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/studios');
    await harness.fixture.whenStable();
    pending().flush({ message: 'boom' }, { status: 500, statusText: 'Server Error' });
    await harness.fixture.whenStable();
    expect(el().querySelector('.error[role=alert]')).not.toBeNull();
  });

  it.runIf(!FULL_BUILD)('the normal build has no menu: no ⋮ button and the browser keeps its own menu', async () => {
    await render([company('1', 'A24', 2)]);
    expect(el().querySelector('.more')).toBeNull();
    const card = el().querySelector('.company') as HTMLElement;
    const event = new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: 5, clientY: 5 });
    card.dispatchEvent(event);
    expect(event.defaultPrevented).toBe(false);
  });

  it.runIf(FULL_BUILD)('the full build offers Hide studio on a card and saves it without reloading the page', async () => {
    await render([company('1', 'A24', 2, { hidden: false })]);
    (el().querySelector('.more') as HTMLButtonElement).click();
    await harness.fixture.whenStable();
    const item = [...document.querySelectorAll('.company-menu button[mat-menu-item]')].find(
      (b) => b.textContent?.trim() === 'Hide studio',
    ) as HTMLButtonElement;
    expect(item).toBeTruthy();
    item.click();
    const save = http.expectOne('/api/studios/1');
    expect(save.request.method).toBe('PATCH');
    expect(save.request.body).toEqual({ hidden: true });
    save.flush({});
    await harness.fixture.whenStable();
    // no new list request: the card changed in place, and it shows its mark
    http.expectNone((r) => r.url === STUDIOS);
    expect(el().querySelector('.company .shade')).not.toBeNull();
    expect(names()).toEqual(['A24']);
  });

  it.runIf(FULL_BUILD)('the full build hides a network through the network endpoint; Only hidden filters the list', async () => {
    await render(
      [company('9', 'HBO', 4, { hidden: false }), company('8', 'Secret', 1, { hidden: true })],
      '/studios?kind=networks',
      NETWORKS,
    );
    expect(names()).toEqual(['HBO', 'Secret']);
    (el().querySelector('.more') as HTMLButtonElement).click();
    await harness.fixture.whenStable();
    const item = [...document.querySelectorAll('.company-menu button[mat-menu-item]')].find(
      (b) => b.textContent?.trim() === 'Hide network',
    ) as HTMLButtonElement;
    item.click();
    http.expectOne('/api/networks/9').flush({});
    await harness.fixture.whenStable();

    (el().querySelector('app-company-list-options button') as HTMLButtonElement).click();
    await harness.fixture.whenStable();
    expect(url()).toBe('/studios?kind=networks&hidden=1');
    http.expectNone((r) => r.url === NETWORKS);
    expect(names()).toEqual(['HBO', 'Secret']);
    expect(count()).toBe('2 networks');
  });
});
