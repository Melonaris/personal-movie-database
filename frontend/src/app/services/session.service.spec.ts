import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { sessionInterceptor } from '../interceptors/session.interceptor';
import { BUILD_ID } from '../utils/build-id';
import { PageLoadService } from './page-load.service';
import { SessionService } from './session.service';

describe('SessionService (with the interceptor)', () => {
  let http: HttpTestingController;
  let reload: ReturnType<typeof vi.fn>;

  /** A freshly loaded page: everything new but the tab's storage. */
  function loadPage(): void {
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([sessionInterceptor])),
        provideHttpClientTesting(),
        { provide: PageLoadService, useValue: { reload } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(SessionService);
  }

  function call(status: number, build?: string): void {
    TestBed.inject(HttpClient)
      .get('/api/entries')
      .subscribe({ error: () => undefined });
    http
      .expectOne('/api/entries')
      .flush(null, { status, statusText: String(status), headers: build ? { 'X-Build': build } : {} });
  }

  beforeEach(() => {
    reload = vi.fn();
    loadPage();
  });

  afterEach(() => {
    http.verify();
    vi.restoreAllMocks();
    sessionStorage.clear();
  });

  it('stays while the answers name this build, or none', () => {
    call(200, BUILD_ID);
    call(404, BUILD_ID);
    call(200);
    call(500);
    expect(reload).not.toHaveBeenCalled();
  });

  it('a 401 loads the page again, once', () => {
    call(401);
    call(401);
    expect(reload).toHaveBeenCalledOnce();
  });

  it('another build in an answer, also in a failed one, loads the page again', () => {
    call(200, 'other');
    expect(reload).toHaveBeenCalledOnce();
    call(200, BUILD_ID); // still running when the page was already being replaced
    loadPage();
    call(404, 'other');
    expect(reload).toHaveBeenCalledTimes(2);
  });

  it('a page load that did not help is not repeated until an answer fits again', () => {
    call(401);
    loadPage();
    call(401);
    call(200, 'other');
    expect(reload).toHaveBeenCalledOnce();
    call(200, BUILD_ID);
    call(401);
    expect(reload).toHaveBeenCalledTimes(2);
  });

  it('without a session storage it never loads the page by itself', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new Error('blocked');
    });
    call(401);
    expect(reload).not.toHaveBeenCalled();
  });

  it('a tab that comes back to the front asks whether the session is still the same', () => {
    const state = vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('hidden');
    document.dispatchEvent(new Event('visibilitychange'));
    http.expectNone('/api/version');
    state.mockReturnValue('visible');
    document.dispatchEvent(new Event('visibilitychange'));
    http.expectOne('/api/version').flush(null, { status: 401, statusText: 'Unauthorized' });
    expect(reload).toHaveBeenCalledOnce();
  });
});
