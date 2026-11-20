import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { WatchService } from './watch.service';

describe('WatchService', () => {
  let service: WatchService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(WatchService);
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

  it('talks to the watch log endpoints', () => {
    service.events('e1').subscribe();
    expectCall('GET', '/api/entries/e1/watch-events');
    service.logEvent('e1', { watchedOn: '2024-01-01' }).subscribe();
    expectCall('POST', '/api/entries/e1/watch-events', { watchedOn: '2024-01-01' });
    service.updateEvent('e1', 'w1', { watchedOn: '2024-02-02' }).subscribe();
    expectCall('PUT', '/api/entries/e1/watch-events/w1', { watchedOn: '2024-02-02' });
    service.deleteEvent('e1', 'w1').subscribe();
    expectCall('DELETE', '/api/entries/e1/watch-events/w1');
  });

  it('talks to the watchthrough endpoints', () => {
    service.watchthroughs('e1').subscribe();
    expectCall('GET', '/api/entries/e1/watchthroughs');
    service.start('e1', { currentSeason: 1, currentEpisode: 1 }).subscribe();
    expectCall('POST', '/api/entries/e1/watchthroughs', { currentSeason: 1, currentEpisode: 1 });
    service.setProgress('e1', 'p1', { currentSeason: 2, currentEpisode: 5 }).subscribe();
    expectCall('PUT', '/api/entries/e1/watchthroughs/p1/progress', { currentSeason: 2, currentEpisode: 5 });
    service.deleteWatchthrough('e1', 'p1').subscribe();
    expectCall('DELETE', '/api/entries/e1/watchthroughs/p1');
  });

  it("finishes and abandons on the user's local day", () => {
    // 00:30 local time: in Central Europe still the previous day in UTC
    vi.setSystemTime(new Date(2026, 0, 2, 0, 30));
    try {
      service.finish('e1', 'p1').subscribe();
      expectCall('POST', '/api/entries/e1/watchthroughs/p1/finish', { finishedOn: '2026-01-02' });
      service.abandon('e1', 'p1').subscribe();
      expectCall('POST', '/api/entries/e1/watchthroughs/p1/abandon', { finishedOn: '2026-01-02' });
    } finally {
      vi.useRealTimers();
    }
  });

  it('loads "Continue watching"', () => {
    service.continueWatching().subscribe();
    expectCall('GET', '/api/continue-watching');
  });
});
