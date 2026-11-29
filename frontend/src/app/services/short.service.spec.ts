import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ShortService } from './short.service';

describe('ShortService', () => {
  let service: ShortService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(ShortService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  function expectCall(method: string, url: string, body?: unknown) {
    const req = http.expectOne(url);
    expect(req.request.method).toBe(method);
    if (body !== undefined) {
      expect(req.request.body).toEqual(body);
    }
    req.flush(null);
  }

  it('talks to the shorts endpoints of an entry', () => {
    service.list('e1').subscribe();
    expectCall('GET', '/api/entries/e1/shorts');
    service.add('e1', ['a', 'b']).subscribe();
    expectCall('POST', '/api/entries/e1/shorts', { links: ['a', 'b'] });
    service.order('e1', ['s2', 's1']).subscribe();
    expectCall('PUT', '/api/entries/e1/shorts/order', { ids: ['s2', 's1'] });
    service.remove('e1', 's1').subscribe();
    expectCall('DELETE', '/api/entries/e1/shorts/s1');
  });

  it('encodes the ids', () => {
    service.list('../x').subscribe();
    expectCall('GET', '/api/entries/..%2Fx/shorts');
    service.remove('e1', 'a/b').subscribe();
    expectCall('DELETE', '/api/entries/e1/shorts/a%2Fb');
  });
});
