import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { SimilarMedia } from '../models/tmdb.model';
import { TmdbService } from './tmdb.service';

describe('TmdbService', () => {
  let service: TmdbService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(TmdbService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('searches and previews with the type', () => {
    service.search('Heat', 'MOVIE').subscribe();
    const search = http.expectOne((r) => r.url === '/api/tmdb/search');
    expect(search.request.params.get('query')).toBe('Heat');
    expect(search.request.params.get('type')).toBe('MOVIE');
    search.flush([]);
    service.preview(949, 'MOVIE').subscribe();
    const preview = http.expectOne((r) => r.url === '/api/tmdb/preview');
    expect(preview.request.params.get('tmdbId')).toBe('949');
    expect(preview.request.params.get('type')).toBe('MOVIE');
    preview.flush({ type: 'MOVIE', tmdbId: 949 });
  });

  it("reads an entry's comparison screen and its similar media (step 33), the id encoded", () => {
    service.diff('e1').subscribe();
    http.expectOne('/api/entries/e1/tmdb-diff').flush({});
    const items: SimilarMedia[] = [{ tmdbId: 136795, type: 'MOVIE', title: 'The Heat', year: 2013, entryId: 'e2' }];
    let got: SimilarMedia[] | undefined;
    service.similarMedia('../e1').subscribe((list) => (got = list));
    const req = http.expectOne('/api/entries/..%2Fe1/similar-media');
    expect(req.request.method).toBe('GET');
    req.flush(items);
    expect(got).toEqual(items);
  });
});
