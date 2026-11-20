import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { FULL_BUILD } from '../../testing/build-variant';
import { FULL_FIELDS, NORMAL_FIELDS, fullEntry, normalEntry, page } from '../../testing/test-entries';
import { ListPage } from './list.page';

describe('ListPage', () => {
  let fixture: ComponentFixture<ListPage>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [ListPage],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function render(fields: object[], entries: object) {
    fixture = TestBed.createComponent(ListPage);
    fixture.detectChanges();
    http.expectOne('/api/fields').flush(fields);
    http.expectOne((r) => r.url === '/api/entries').flush(entries);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;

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
    let req = http.expectOne((r) => r.url === '/api/entries');
    expect(req.request.params.get('hidden')).toBe('true');
    expect(req.request.params.get('page')).toBe('0');
    req.flush(page([fullEntry('2', 'Secret', true)]));
    // the filter stays on through other changes, and off again leaves the parameter out
    fixture.componentInstance.setFilter('WATCHED');
    req = http.expectOne((r) => r.url === '/api/entries');
    expect(req.request.params.get('hidden')).toBe('true');
    req.flush(page([]));
    await fixture.whenStable();
    (el().querySelector('.hidden-filter [role=switch]') as HTMLButtonElement).click();
    req = http.expectOne((r) => r.url === '/api/entries');
    expect(req.request.params.has('hidden')).toBe(false);
    req.flush(page([]));
  });

  it.runIf(!FULL_BUILD)('the normal build has no hidden filter and no icon, even for full-mode data', async () => {
    await render(FULL_FIELDS, page([fullEntry('2', 'Secret', true)]));
    expect(el().querySelector('.hidden-icon')).toBeNull();
    expect(el().querySelector('.hidden-filter')).toBeNull();
  });

  it('shows the page of the last request when an earlier response arrives later', async () => {
    await render(NORMAL_FIELDS, page([]));
    fixture.componentInstance.setFilter('WATCHED');
    fixture.componentInstance.setFilter('WATCHLIST');
    const [watched, watchlist] = http.match((r) => r.url === '/api/entries');
    expect(watchlist.request.params.get('filter')).toBe('WATCHLIST');
    watchlist.flush(page([normalEntry('2', 'Ronin')]));
    if (!watched.cancelled) watched.flush(page([normalEntry('1', 'Heat')]));
    await fixture.whenStable();
    expect(fixture.componentInstance.entries().map((e) => e.title)).toEqual(['Ronin']);
    expect(el().textContent).not.toContain('Heat');
  });

  it('quick filters and type go to the backend', async () => {
    await render(NORMAL_FIELDS, page([]));
    fixture.componentInstance.setFilter('WATCHLIST');
    let req = http.expectOne((r) => r.url === '/api/entries');
    expect(req.request.params.get('filter')).toBe('WATCHLIST');
    expect(req.request.params.has('hidden')).toBe(false);
    req.flush(page([]));
    fixture.componentInstance.setFilter('WATCHING');
    req = http.expectOne((r) => r.url === '/api/entries');
    expect(req.request.params.get('filter')).toBe('WATCHING');
    req.flush(page([]));
    fixture.componentInstance.setType('SERIES');
    req = http.expectOne((r) => r.url === '/api/entries');
    expect(req.request.params.get('type')).toBe('SERIES');
    req.flush(page([]));
  });
});
