import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { PictureTask } from '../models/cast.model';
import { Page } from '../models/entry.model';
import { PersonService } from './person.service';

describe('PersonService', () => {
  let service: PersonService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(PersonService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('sets and removes a picture by URL', () => {
    service.setPicture('a/b', 'https://example.org/a.jpg').subscribe();
    const put = http.expectOne({ method: 'PUT', url: '/api/people/a%2Fb/picture' });
    expect(put.request.body).toEqual({ pictureUrl: 'https://example.org/a.jpg' });
    put.flush({ id: 'a/b', name: 'Ann' });
    service.removePicture('p1').subscribe();
    http.expectOne({ method: 'DELETE', url: '/api/people/p1/picture' }).flush(null, { status: 204, statusText: '' });
  });

  it('marks a picture as left empty and clears the mark (step 25)', () => {
    let marked = false;
    service.markPictureUnknown('a/b').subscribe(() => (marked = true));
    const put = http.expectOne({ method: 'PUT', url: '/api/people/a%2Fb/picture-unknown' });
    expect(put.request.body).toBeNull();
    put.flush(null, { status: 204, statusText: 'No Content' });
    expect(marked).toBe(true);

    let cleared = false;
    service.clearPictureUnknown('p1').subscribe(() => (cleared = true));
    http
      .expectOne({ method: 'DELETE', url: '/api/people/p1/picture-unknown' })
      .flush(null, { status: 204, statusText: 'No Content' });
    expect(cleared).toBe(true);
  });

  it('loads a page of actor picture tasks with its page and size (step 25)', () => {
    const body: Page<PictureTask> = {
      items: [{ person: { id: 'p1', name: 'Ann' }, entryCount: 2 }],
      total: 7,
      page: 1,
      size: 5,
    };
    let page: Page<PictureTask> | undefined;
    service.pictureTasks(1, 5).subscribe((p) => (page = p));
    const req = http.expectOne((r) => r.url === '/api/people/picture-tasks');
    expect(req.request.method).toBe('GET');
    expect(req.request.params.get('page')).toBe('1');
    expect(req.request.params.get('size')).toBe('5');
    req.flush(body);
    expect(page).toEqual(body);
  });
});
