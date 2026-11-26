import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { RankingRound, RankingStatus, RoundPlace, RoundSubmission } from '../models/ranking.model';

const BASE = '/api/ranking';

/**
 * The ranking endpoints (step 23.4, plan.md → Feature 14 "Endpoints and hidden mode"). Every refused submit is the same
 * plain 400; the caller only offers a new round, it never tells why.
 */
@Injectable({ providedIn: 'root' })
export class RankingService {
  private readonly http = inject(HttpClient);

  /** The next round, or `null` when fewer than 5 entries are eligible (the endpoint's 204). `include` is in it. */
  round(include?: string | null): Observable<RankingRound | null> {
    const params = include ? new HttpParams().set('include', include) : undefined;
    return this.http
      .get<RankingRound | null>(`${BASE}/round`, { params, observe: 'response' })
      .pipe(map((res) => (res.status === 204 ? null : res.body)));
  }

  /** Stores a round: the token of its pick and the 5 places. */
  submit(token: string, places: RoundPlace[]): Observable<void> {
    const body: RoundSubmission = { token, places };
    return this.http.post<void>(`${BASE}/rounds`, body);
  }

  status(): Observable<RankingStatus> {
    return this.http.get<RankingStatus>(`${BASE}/status`);
  }
}
