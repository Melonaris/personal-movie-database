import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { VersionService } from './version.service';

describe('VersionService', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });

  function current(answer: (request: ReturnType<HttpTestingController['expectOne']>) => void): string | undefined {
    let got: string | undefined;
    TestBed.inject(VersionService)
      .current()
      .subscribe((v) => (got = v));
    answer(http.expectOne('/version.json'));
    return got;
  }

  it('names the version of the server', () => {
    expect(current((r) => r.flush({ version: '2.3.4' }))).toBe('2.3.4');
  });

  it('is development-SNAPSHOT when the server names none', () => {
    expect(current((r) => r.flush({ version: '' }))).toBe('development-SNAPSHOT');
  });

  it('is development-SNAPSHOT when there is no such file', () => {
    expect(current((r) => r.flush('not found', { status: 404, statusText: 'Not Found' }))).toBe('development-SNAPSHOT');
  });
});
