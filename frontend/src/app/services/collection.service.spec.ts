import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CollectionService } from './collection.service';

describe('CollectionService', () => {
  let service: CollectionService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(CollectionService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lists and gets collections', () => {
    service.list().subscribe();
    http.expectOne({ method: 'GET', url: '/api/collections' }).flush([]);
    service.get('c1').subscribe();
    http.expectOne({ method: 'GET', url: '/api/collections/c1' }).flush({});
  });

  it('gets an entry page of a collection with only the parameters given', () => {
    service.entries('c1').subscribe();
    const plain = http.expectOne((r) => r.url === '/api/collections/c1/entries');
    expect(plain.request.params.keys()).toEqual([]);
    plain.flush({ items: [], total: 0, page: 0, size: 25 });
    service.entries('c1', { type: 'SERIES', page: 0, size: 50 }).subscribe();
    const req = http.expectOne((r) => r.url === '/api/collections/c1/entries');
    expect(req.request.params.get('type')).toBe('SERIES');
    expect(req.request.params.get('page')).toBe('0');
    expect(req.request.params.get('size')).toBe('50');
    req.flush({ items: [], total: 0, page: 0, size: 50 });
  });

  it("gets an entry's collections", () => {
    service.ofEntry('e1').subscribe();
    http.expectOne({ method: 'GET', url: '/api/entries/e1/collections' }).flush([]);
  });

  it('creates, edits and deletes', () => {
    service.create({ name: 'Marvel', entryIds: ['e1'] }).subscribe();
    const create = http.expectOne({ method: 'POST', url: '/api/collections' });
    expect(create.request.body).toEqual({ name: 'Marvel', entryIds: ['e1'] });
    create.flush({});
    service.update('c1', { description: null }).subscribe();
    const patch = http.expectOne({ method: 'PATCH', url: '/api/collections/c1' });
    expect(patch.request.body).toEqual({ description: null });
    patch.flush({});
    service.remove('c1').subscribe();
    http.expectOne({ method: 'DELETE', url: '/api/collections/c1' }).flush(null, { status: 204, statusText: 'No Content' });
  });

  it('links and unlinks children and entries', () => {
    service.addChild('c1', 'c2').subscribe();
    http.expectOne({ method: 'PUT', url: '/api/collections/c1/children/c2' }).flush(null);
    service.removeChild('c1', 'c2').subscribe();
    http.expectOne({ method: 'DELETE', url: '/api/collections/c1/children/c2' }).flush(null);
    service.addEntry('c1', 'e1').subscribe();
    http.expectOne({ method: 'PUT', url: '/api/collections/c1/entries/e1' }).flush(null);
    service.removeEntry('c1', 'e1').subscribe();
    http.expectOne({ method: 'DELETE', url: '/api/collections/c1/entries/e1' }).flush(null);
    service.addEntries('c1', ['e1', 'e2']).subscribe();
    const bulk = http.expectOne({ method: 'POST', url: '/api/collections/c1/entries' });
    expect(bulk.request.body).toEqual({ entryIds: ['e1', 'e2'] });
    bulk.flush(null);
  });

  it('encodes every id in its URLs, so an id with "/" or ".." stays one path segment', () => {
    const odd = '../x/..';
    const enc = encodeURIComponent(odd);
    expect(enc).toBe('..%2Fx%2F..');
    service.get(odd).subscribe();
    http.expectOne({ method: 'GET', url: `/api/collections/${enc}` }).flush({});
    service.entries(odd).subscribe();
    http
      .expectOne((r) => r.method === 'GET' && r.url === `/api/collections/${enc}/entries`)
      .flush({ items: [], total: 0, page: 0, size: 25 });
    service.ofEntry(odd).subscribe();
    http.expectOne({ method: 'GET', url: `/api/entries/${enc}/collections` }).flush([]);
    service.update(odd, {}).subscribe();
    http.expectOne({ method: 'PATCH', url: `/api/collections/${enc}` }).flush({});
    service.remove(odd).subscribe();
    http.expectOne({ method: 'DELETE', url: `/api/collections/${enc}` }).flush(null);
    service.addChild(odd, 'a/b').subscribe();
    http.expectOne({ method: 'PUT', url: `/api/collections/${enc}/children/a%2Fb` }).flush(null);
    service.removeChild(odd, 'a/b').subscribe();
    http.expectOne({ method: 'DELETE', url: `/api/collections/${enc}/children/a%2Fb` }).flush(null);
    service.addEntry(odd, 'a/b').subscribe();
    http.expectOne({ method: 'PUT', url: `/api/collections/${enc}/entries/a%2Fb` }).flush(null);
    service.removeEntry(odd, 'a/b').subscribe();
    http.expectOne({ method: 'DELETE', url: `/api/collections/${enc}/entries/a%2Fb` }).flush(null);
    service.addEntries(odd, ['e1']).subscribe();
    http.expectOne({ method: 'POST', url: `/api/collections/${enc}/entries` }).flush(null);
  });
});
