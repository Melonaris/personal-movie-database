import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { SavedSearchService } from './saved-search.service';

describe('SavedSearchService', () => {
  let service: SavedSearchService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(SavedSearchService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lists, creates and deletes through /api/saved-searches', () => {
    service.list().subscribe();
    http.expectOne({ method: 'GET', url: '/api/saved-searches' }).flush([]);
    service.create({ name: 'x', sort: [{ field: 'title', dir: 'ASC' }] }).subscribe();
    expect(http.expectOne({ method: 'POST', url: '/api/saved-searches' }).request.body).toEqual({
      name: 'x',
      sort: [{ field: 'title', dir: 'ASC' }],
    });
    service.delete('a/b').subscribe();
    http.expectOne({ method: 'DELETE', url: '/api/saved-searches/a%2Fb' }).flush(null);
  });
});
