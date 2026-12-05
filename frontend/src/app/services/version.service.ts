import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, map, of } from 'rxjs';
import { DEV_VERSION } from '../utils/app-info';

/** The version of the running app, as the server names it in `/version.json` (the container's `APP_VERSION`). */
@Injectable({ providedIn: 'root' })
export class VersionService {
  private readonly http = inject(HttpClient);

  /** The server's version; {@link DEV_VERSION} if it names none or there is no such file. */
  current(): Observable<string> {
    return this.http.get<{ version?: unknown } | null>('/version.json').pipe(
      map((body) => (typeof body?.version === 'string' && body.version ? body.version : DEV_VERSION)),
      catchError(() => of(DEV_VERSION)),
    );
  }
}
