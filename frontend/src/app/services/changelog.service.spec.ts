import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ChangelogVersion } from '../models/changelog.model';
import { ChangelogService } from './changelog.service';

describe('ChangelogService', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('loads the versions from the API', () => {
    const versions: ChangelogVersion[] = [
      { version: '1.4.0', date: '2026-12-06', sections: [{ title: 'Added', items: ['The changelog page'] }] },
    ];
    let got: ChangelogVersion[] | undefined;
    TestBed.inject(ChangelogService)
      .versions()
      .subscribe((v) => (got = v));
    const request = http.expectOne('/api/changelog');
    expect(request.request.method).toBe('GET');
    request.flush(versions);
    expect(got).toEqual(versions);
  });

  it('passes a failure on to the page', () => {
    let failed = false;
    TestBed.inject(ChangelogService)
      .versions()
      .subscribe({ error: () => (failed = true) });
    http.expectOne('/api/changelog').flush(null, { status: 500, statusText: 'Server Error' });
    expect(failed).toBe(true);
  });
});
