import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { FULL_BUILD } from '../testing/build-variant';
import { LabelOptionsService } from './label-options.service';

describe('LabelOptionsService', () => {
  let service: LabelOptionsService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(LabelOptionsService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it.runIf(!FULL_BUILD)('the normal stand-in sends nothing', () => {
    let done = false;
    service.save('studio', 's1', { x: 1 }).subscribe(() => (done = true));
    expect(done).toBe(true);
    http.expectNone(() => true);
  });

  it.runIf(!FULL_BUILD)('the normal stand-in sends nothing for a genre either', () => {
    let done = false;
    service.save('genre', 'g1', { hidden: true }).subscribe(() => (done = true));
    expect(done).toBe(true);
    http.expectNone(() => true);
  });

  it.runIf(!FULL_BUILD)('the normal stand-in sends nothing for a tag either', () => {
    let done = false;
    service.save('tag', 't1', { hidden: true }).subscribe(() => (done = true));
    http.expectNone('/api/tags/t1');
    expect(done).toBe(true);
  });

  it.runIf(FULL_BUILD)('full build: patches the tag', () => {
    service.save('tag', 't 1', { hidden: true }).subscribe();
    const tag = http.expectOne('/api/tags/t%201');
    expect(tag.request.method).toBe('PATCH');
    expect(tag.request.body).toEqual({ hidden: true });
    tag.flush({});
  });

  it.runIf(FULL_BUILD)('full build: patches the genre', () => {
    service.save('genre', 'g 1', { hidden: true }).subscribe();
    const genre = http.expectOne('/api/genres/g%201');
    expect(genre.request.method).toBe('PATCH');
    expect(genre.request.body).toEqual({ hidden: true });
    genre.flush({});
  });

  it.runIf(FULL_BUILD)('full build: patches the studio or network', () => {
    service.save('studio', 's 1', { x: 1 }).subscribe();
    const studio = http.expectOne('/api/studios/s%201');
    expect(studio.request.method).toBe('PATCH');
    expect(studio.request.body).toEqual({ x: 1 });
    studio.flush({});
    service.save('network', 'n1', { x: 2 }).subscribe();
    const network = http.expectOne('/api/networks/n1');
    expect(network.request.method).toBe('PATCH');
    expect(network.request.body).toEqual({ x: 2 });
    network.flush({});
  });

  it.runIf(!FULL_BUILD)('the normal stand-in deletes nothing', () => {
    let done = false;
    service.remove('tag', 't1').subscribe(() => (done = true));
    http.expectNone('/api/tags/t1');
    expect(done).toBe(true);
  });

  it.runIf(FULL_BUILD)('full build: deletes the tag', () => {
    service.remove('tag', 't 1').subscribe();
    const req = http.expectOne('/api/tags/t%201');
    expect(req.request.method).toBe('DELETE');
    req.flush(null);
  });
});
