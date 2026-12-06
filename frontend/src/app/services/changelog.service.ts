import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { ChangelogVersion } from '../models/changelog.model';

/** What is new in each version, for the changelog page; the server decides which entries the session gets. */
@Injectable({ providedIn: 'root' })
export class ChangelogService {
  private readonly http = inject(HttpClient);

  /** Every released version with entries, newest first. */
  versions(): Observable<ChangelogVersion[]> {
    return this.http.get<ChangelogVersion[]>('/api/changelog');
  }
}
