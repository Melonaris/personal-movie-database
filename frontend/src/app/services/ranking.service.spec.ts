import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { RankingRound, RankingStatus } from '../models/ranking.model';
import { RankingService } from './ranking.service';

describe('RankingService', () => {
  let service: RankingService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(RankingService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  const round: RankingRound = {
    token: 't1',
    entries: [{ id: 'e1', type: 'MOVIE', title: 'Heat', year: 1995, posterPath: '/h.jpg' }],
  };

  it('picks a round, with the entry to include', () => {
    let got: RankingRound | null | undefined;
    service.round().subscribe((r) => (got = r));
    const req = http.expectOne('/api/ranking/round');
    expect(req.request.method).toBe('GET');
    req.flush(round);
    expect(got).toEqual(round);

    service.round('e 1').subscribe();
    const withInclude = http.expectOne((r) => r.url === '/api/ranking/round');
    expect(withInclude.request.params.get('include')).toBe('e 1');
    withInclude.flush(round);
  });

  it('answers null when fewer than 5 entries are eligible (204)', () => {
    let got: RankingRound | null | undefined;
    service.round(null).subscribe((r) => (got = r));
    http.expectOne('/api/ranking/round').flush(null, { status: 204, statusText: 'No Content' });
    expect(got).toBeNull();
  });

  it('submits the token and the places', () => {
    let done = false;
    service.submit('t1', [{ entry: 'e1', place: 1 }]).subscribe(() => (done = true));
    const req = http.expectOne('/api/ranking/rounds');
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ token: 't1', places: [{ entry: 'e1', place: 1 }] });
    req.flush(null, { status: 204, statusText: 'No Content' });
    expect(done).toBe(true);
  });

  it('reads the status', () => {
    const status: RankingStatus = { needsRounds: true, canRank: true, unranked: 3 };
    let got: RankingStatus | undefined;
    service.status().subscribe((s) => (got = s));
    http.expectOne('/api/ranking/status').flush(status);
    expect(got).toEqual(status);
  });
});
