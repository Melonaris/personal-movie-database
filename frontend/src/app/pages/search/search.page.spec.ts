import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SavedSearch } from '../../models/search.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { FULL_FIELDS, NORMAL_FIELDS, fullEntry, normalEntry, page } from '../../testing/test-entries';
import { newCondition, newGroup } from '../../utils/search-query';
import { RELEASE_DATE, STATUS } from '../../testing/test-fields';
import { SearchPage } from './search.page';

describe('SearchPage', () => {
  let fixture: ComponentFixture<SearchPage>;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      imports: [SearchPage],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function render(fields: object[], saved: SavedSearch[] = []) {
    fixture = TestBed.createComponent(SearchPage);
    fixture.detectChanges();
    http.expectOne('/api/fields').flush(fields);
    http.expectOne('/api/saved-searches').flush(saved);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const page_ = () => fixture.componentInstance;

  function fieldOptions(): string[] {
    page_().query.set(newGroup('AND', [newCondition()]));
    fixture.detectChanges();
    return [...el().querySelectorAll('.field-input option')].map((o) => (o as HTMLOptionElement).value);
  }

  it('normal mode offers no hidden field, renders no hidden icon and no trace of a hidden mode', async () => {
    await render(NORMAL_FIELDS);
    expect(fieldOptions()).not.toContain('hidden');
    expect(fieldOptions()).not.toContain('posterPath');
    page_().quickText.set('heat');
    page_().quickSearch();
    http.expectOne('/api/entries/search').flush(page([normalEntry('1', 'Heat')]));
    await fixture.whenStable();
    expect(el().querySelectorAll('.entry-row').length).toBe(1);
    expect(el().querySelector('.hidden-icon')).toBeNull();
    expect(el().textContent).not.toMatch(/hidden/i);
    expect(el().textContent).toContain('Movie · 1995 · Watched');
  });

  it('offers the fields /api/fields lists, so full mode also gets the hidden field', async () => {
    await render(FULL_FIELDS);
    expect(fieldOptions()).toContain('hidden');
    page_().search();
    http.expectOne('/api/entries/search').flush(page([]));
  });

  it.runIf(FULL_BUILD)('full mode marks hidden results', async () => {
    await render(FULL_FIELDS);
    page_().search();
    http.expectOne('/api/entries/search').flush(page([fullEntry('1', 'Heat', false), fullEntry('2', 'Secret', true)]));
    await fixture.whenStable();
    const rows = [...el().querySelectorAll('.entry-row')];
    expect(rows[0].querySelector('.hidden-icon')).toBeNull();
    expect(rows[1].querySelector('.hidden-icon')).not.toBeNull();
  });

  it('the quick search adds a title condition and sends the tree with sort and page', async () => {
    await render(NORMAL_FIELDS);
    page_().query.set(newGroup('AND', [newCondition(STATUS, 'EQ', ['WATCHED'])]));
    page_().setSortDir('DESC');
    page_().quickText.set('  heat ');
    page_().quickSearch();
    const req = http.expectOne('/api/entries/search');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({
      filter: {
        op: 'AND',
        children: [
          { field: 'status', cmp: 'EQ', value: 'WATCHED' },
          { field: 'title', cmp: 'CONTAINS', value: 'heat' },
        ],
      },
      sort: [{ field: 'title', dir: 'DESC' }],
      page: 0,
      size: 50,
    });
    req.flush(page([]));
    await fixture.whenStable();
    expect(el().textContent).toContain('Nothing matches.');
    expect(page_().quickText()).toBe('');
  });

  it('an empty query sends no filter; incomplete conditions are left out and counted', async () => {
    await render(NORMAL_FIELDS);
    page_().query.set(newGroup('AND', [newCondition(RELEASE_DATE, 'BETWEEN', ['2000-01-01', ''])]));
    fixture.detectChanges();
    expect(el().querySelector('.incomplete-count')?.textContent).toContain('1 condition is incomplete');
    expect(page_().request().filter).toBeUndefined();
    page_().setSortField('releaseDate');
    page_().search();
    const req = http.expectOne('/api/entries/search');
    expect(req.request.body).toEqual({ sort: [{ field: 'releaseDate', dir: 'ASC' }], page: 0, size: 50 });
    req.flush(page([]));
  });

  it('shows the errors of a rejected search', async () => {
    await render(NORMAL_FIELDS);
    page_().search();
    http
      .expectOne('/api/entries/search')
      .flush({ errors: { 'filter.field': 'is not a known field' } }, { status: 400, statusText: 'Bad Request' });
    await fixture.whenStable();
    expect(el().querySelector('.error')?.textContent).toContain('Field is not a known field');
  });

  it('shows a condition error under the row it belongs to, even with an incomplete row before it', async () => {
    await render(NORMAL_FIELDS);
    const incomplete = newCondition(STATUS, 'EQ', []);
    const date = newCondition(RELEASE_DATE, 'GTE', ['2015-01-01']);
    page_().query.set(newGroup('AND', [incomplete, date]));
    page_().search();
    http
      .expectOne('/api/entries/search')
      .flush(
        { errors: { 'filter.children[0].value': 'must be a date', 'sort[0].field': 'is not a known field' } },
        { status: 400, statusText: 'Bad Request' },
      );
    await fixture.whenStable();
    const row = (id: number) => el().querySelector(`.query-condition[data-id="${id}"]`)!;
    expect(row(date.id).querySelector('.condition-error')?.textContent).toContain('must be a date');
    expect(row(incomplete.id).querySelector('.condition-error')).toBeNull();
    const pageErrors = el().querySelector('.error')?.textContent ?? '';
    expect(pageErrors).toContain('Sort 1 field is not a known field');
    expect(pageErrors).not.toContain('filter.children');
  });

  it('shows the results of the last search when an earlier response arrives later', async () => {
    await render(NORMAL_FIELDS);
    page_().search();
    page_().setSortDir('DESC');
    page_().search();
    const [first, second] = http.match('/api/entries/search');
    expect(second.request.body.sort).toEqual([{ field: 'title', dir: 'DESC' }]);
    second.flush(page([normalEntry('2', 'Ronin')]));
    if (!first.cancelled) first.flush(page([normalEntry('1', 'Heat')]));
    await fixture.whenStable();
    expect(page_().results().map((e) => e.title)).toEqual(['Ronin']);
    expect(el().textContent).not.toContain('Heat');
  });

  it('keeps the tag suggestions of the last query when an earlier response arrives later', async () => {
    await render(NORMAL_FIELDS);
    page_().onLabelSearch({ field: 'tag', q: 'dr' });
    page_().onLabelSearch({ field: 'tag', q: 'dra' });
    const [dr, dra] = http.match((r) => r.url === '/api/tags');
    dra.flush([{ id: '2', name: 'drama' }]);
    if (!dr.cancelled) dr.flush([{ id: '1', name: 'dread' }]);
    expect(page_().suggestions()['tag']).toEqual([{ id: '2', name: 'drama' }]);
  });

  it('asks the label service for tag suggestions and passes them down', async () => {
    await render(NORMAL_FIELDS);
    page_().onLabelSearch({ field: 'tag', q: 'cri' });
    const req = http.expectOne((r) => r.url === '/api/tags');
    expect(req.request.params.get('q')).toBe('cri');
    req.flush([{ id: 't1', name: 'crime' }]);
    expect(page_().suggestions()['tag']).toEqual([{ id: 't1', name: 'crime' }]);
    page_().onLabelSearch({ field: 'title', q: 'x' });
  });

  it('asks for actor suggestions for the actor condition (step 13, D2)', async () => {
    await render(NORMAL_FIELDS);
    page_().onLabelSearch({ field: 'actor', q: 'sell' });
    const req = http.expectOne((r) => r.url === '/api/people');
    expect(req.request.params.get('q')).toBe('sell');
    req.flush([{ id: 'p1', name: 'Peter Sellers' }]);
    expect(page_().suggestions()['actor']).toEqual([{ id: 'p1', name: 'Peter Sellers' }]);
  });

  describe('saved searches', () => {
    const SAVED: SavedSearch = {
      id: 's1',
      name: 'Old dramas',
      filter: { op: 'AND', children: [{ field: 'releaseDate', cmp: 'LT', value: '2000-01-01' }] },
      sort: [{ field: 'releaseDate', dir: 'DESC' }],
    };

    it('lists the saved searches and loads one into the builder, the sort controls and a search', async () => {
      await render(NORMAL_FIELDS, [SAVED]);
      expect(el().querySelector('.saved-load')?.textContent).toContain('Old dramas');
      (el().querySelector('.saved-load') as HTMLButtonElement).click();
      const req = http.expectOne('/api/entries/search');
      expect(req.request.body).toEqual({
        filter: { op: 'AND', children: [{ field: 'releaseDate', cmp: 'LT', value: '2000-01-01' }] },
        sort: [{ field: 'releaseDate', dir: 'DESC' }],
        page: 0,
        size: 50,
      });
      req.flush(page([normalEntry('1', 'Heat')]));
      await fixture.whenStable();
      expect(page_().sortField()).toBe('releaseDate');
      expect(page_().sortDir()).toBe('DESC');
      expect(page_().query().children.length).toBe(1);
      expect(el().querySelectorAll('.entry-row').length).toBe(1);
    });

    it('saves the current filter and sort without paging, then reloads the list', async () => {
      await render(NORMAL_FIELDS);
      page_().query.set(newGroup('AND', [newCondition(STATUS, 'EQ', ['WATCHED'])]));
      page_().page.set(3);
      page_().saveCurrent('Watched');
      const req = http.expectOne('/api/saved-searches');
      expect(req.request.method).toBe('POST');
      expect(req.request.body).toEqual({
        name: 'Watched',
        filter: { op: 'AND', children: [{ field: 'status', cmp: 'EQ', value: 'WATCHED' }] },
        sort: [{ field: 'title', dir: 'ASC' }],
      });
      req.flush({ id: 's2', name: 'Watched' });
      http.expectOne('/api/saved-searches').flush([{ id: 's2', name: 'Watched' }]);
      await fixture.whenStable();
      expect(page_().saved().map((s) => s.name)).toEqual(['Watched']);
    });

    it('shows the errors of a rejected save', async () => {
      await render(NORMAL_FIELDS);
      page_().saveCurrent('x');
      http
        .expectOne('/api/saved-searches')
        .flush({ errors: { name: 'is required' } }, { status: 400, statusText: 'Bad Request' });
      await fixture.whenStable();
      expect(el().querySelector('.error')?.textContent).toContain('Name is required');
    });

    it('deletes a saved search and reloads the list', async () => {
      await render(NORMAL_FIELDS, [SAVED]);
      (el().querySelector('.saved-remove') as HTMLButtonElement).click();
      const del = http.expectOne('/api/saved-searches/s1');
      expect(del.request.method).toBe('DELETE');
      del.flush(null);
      http.expectOne('/api/saved-searches').flush([]);
      await fixture.whenStable();
      fixture.detectChanges();
      expect(el().querySelector('.saved-empty')).not.toBeNull();
    });
  });
});
