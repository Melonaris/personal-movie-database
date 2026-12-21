import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { PageLoadService } from './page-load.service';
import { EXTRAS_BUILD } from '../testing/extras-variant';
import { ShellExtrasService } from './shell-extras.service';

// The demo variant's cases (`ng test --configuration demo`); skipped in the normal and full variants.
describe.runIf(EXTRAS_BUILD)('ShellExtrasService (demo)', () => {
  let http: HttpTestingController;
  let reload: ReturnType<typeof vi.fn>;
  let service: ShellExtrasService;

  beforeEach(() => {
    reload = vi.fn();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: PageLoadService, useValue: { reload } },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    service = TestBed.inject(ShellExtrasService);
  });

  afterEach(() => http.verify());

  for (const [id, url] of [
    ['reset', '/api/demo/reset'],
    ['expire', '/api/demo/session/expire'],
  ]) {
    it(`${id}: POST ${url}, then loads the page again`, async () => {
      const done = service.run(id);
      const req = http.expectOne(url);
      expect(req.request.method).toBe('POST');
      expect(reload).not.toHaveBeenCalled();
      req.flush(null, { status: 204, statusText: 'No Content' });
      await done;
      expect(reload).toHaveBeenCalledOnce();
    });
  }

  it('refuses an unknown id', async () => {
    await expect(service.run('nope')).rejects.toThrow('nope');
  });
});
