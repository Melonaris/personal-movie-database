import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { CompaniesRequest, CompanyKind, CompanyListItem } from '../models/company.model';

/** The Studios & Networks page: the only HttpClient user of `GET /api/studios/browse` and `GET /api/networks/browse`. */
@Injectable({ providedIn: 'root' })
export class CompanyService {
  private readonly http = inject(HttpClient);

  /** Every studio (or network) the session can see that a live entry it can see carries, with its entry count. */
  browse(kind: CompanyKind, request: CompaniesRequest): Observable<CompanyListItem[]> {
    const params: Record<string, string> = {};
    if (request.q) params['q'] = request.q;
    if (request.sort && request.sort !== 'name') params['sort'] = request.sort;
    return this.http.get<CompanyListItem[]>(kind === 'studio' ? '/api/studios/browse' : '/api/networks/browse', { params });
  }
}
