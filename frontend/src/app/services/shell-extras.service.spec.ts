import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { SESSION_CHANNEL } from './auth.service';
import { PageLoadService } from './page-load.service';
import { EXTRAS_BUILD } from '../testing/extras-variant';
import { ShellExtrasService } from './shell-extras.service';

describe('ShellExtrasService', () => {
  let http: HttpTestingController;
  let reload: ReturnType<typeof vi.fn>;

  beforeEach(() => {
    reload = vi.fn();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: PageLoadService, useValue: { load: vi.fn(), reload } },
        { provide: SESSION_CHANNEL, useValue: null },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it.runIf(!EXTRAS_BUILD)('the stand-in runs nothing: no request, no page load', async () => {
    for (const id of ['', 'reset', 'logout', 'expire', 'anything']) {
      await TestBed.inject(ShellExtrasService).run(id);
    }
    http.expectNone(() => true);
    expect(reload).not.toHaveBeenCalled();
  });
});
