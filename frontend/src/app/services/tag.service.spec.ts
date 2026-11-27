import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { TagService } from './tag.service';

describe('TagService', () => {
  let service: TagService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(TagService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('gets the browse list with no parameters for the plain page', () => {
    let rows: unknown;
    service.browse({}).subscribe((r) => (rows = r));
    const req = http.expectOne((r) => r.url === '/api/tags/browse');
    expect(req.request.method).toBe('GET');
    expect(req.request.params.keys()).toEqual([]);
    req.flush([{ tag: { id: '1', name: 'Drama' }, entryCount: 2 }]);
    expect(rows).toEqual([{ tag: { id: '1', name: 'Drama' }, entryCount: 2 }]);
  });

  it('sends the name text and the entries sort, but not the default name sort', () => {
    service.browse({ q: 'dra', sort: 'entries' }).subscribe();
    const req = http.expectOne((r) => r.url === '/api/tags/browse');
    expect(req.request.params.get('q')).toBe('dra');
    expect(req.request.params.get('sort')).toBe('entries');
    req.flush([]);
    service.browse({ sort: 'name' }).subscribe();
    const plain = http.expectOne((r) => r.url === '/api/tags/browse');
    expect(plain.request.params.keys()).toEqual([]);
    plain.flush([]);
  });
});
