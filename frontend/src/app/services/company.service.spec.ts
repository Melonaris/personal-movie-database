import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { CompanyService } from './company.service';

describe('CompanyService', () => {
  let service: CompanyService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(CompanyService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('gets the studios and the networks from their own endpoints, with no parameters for the plain page', () => {
    let rows: unknown;
    service.browse('studio', {}).subscribe((r) => (rows = r));
    const req = http.expectOne((r) => r.url === '/api/studios/browse');
    expect(req.request.method).toBe('GET');
    expect(req.request.params.keys()).toEqual([]);
    req.flush([{ label: { id: '1', name: 'A24' }, entryCount: 2 }]);
    expect(rows).toEqual([{ label: { id: '1', name: 'A24' }, entryCount: 2 }]);

    service.browse('network', {}).subscribe();
    http.expectOne((r) => r.url === '/api/networks/browse').flush([]);
  });

  it('sends the name text and the entries sort, but not the default name sort', () => {
    service.browse('network', { q: 'hb', sort: 'entries' }).subscribe();
    const req = http.expectOne((r) => r.url === '/api/networks/browse');
    expect(req.request.params.get('q')).toBe('hb');
    expect(req.request.params.get('sort')).toBe('entries');
    req.flush([]);
    service.browse('studio', { sort: 'name' }).subscribe();
    const plain = http.expectOne((r) => r.url === '/api/studios/browse');
    expect(plain.request.params.keys()).toEqual([]);
    plain.flush([]);
  });
});
