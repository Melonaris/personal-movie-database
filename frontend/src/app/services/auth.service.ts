import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, catchError, firstValueFrom, map, of, tap } from 'rxjs';
import { FieldService } from './field.service';
import { PageLoadService } from './page-load.service';

export type LoginResult = 'ok' | 'wrong' | 'limited' | 'error';

/**
 * Login state. The session token lives in an HttpOnly cookie that JavaScript can't read; the frontend only knows
 * whether it is logged in, never which password was used. When the session changes (login, logout, a 401) the app is
 * loaded again, so the server serves the build that belongs to the new session.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly fields = inject(FieldService);
  private readonly page = inject(PageLoadService);
  private readonly state = signal<'unknown' | 'in' | 'out'>('unknown');

  readonly loggedIn = computed(() => this.state() === 'in');
  readonly checked = computed(() => this.state() !== 'unknown');

  /** Asks the backend whether the session cookie is valid. */
  check(): Observable<boolean> {
    return this.http.get('/api/auth/session').pipe(
      map(() => true),
      catchError(() => of(false)),
      tap((ok) => this.state.set(ok ? 'in' : 'out')),
    );
  }

  /** Resolves to true if logged in, checking with the backend only the first time. */
  async ensureChecked(): Promise<boolean> {
    if (this.state() === 'unknown') {
      return firstValueFrom(this.check());
    }
    return this.loggedIn();
  }

  /** Logs in; on success the app is loaded again at the library (nothing of the previous session's app stays). */
  async login(password: string): Promise<LoginResult> {
    try {
      await firstValueFrom(this.http.post('/api/auth/login', { password }));
    } catch (e) {
      const status = e instanceof HttpErrorResponse ? e.status : 0;
      return status === 401 ? 'wrong' : status === 429 ? 'limited' : 'error';
    }
    this.state.set('in');
    this.page.load('/');
    return 'ok';
  }

  async logout(): Promise<void> {
    await firstValueFrom(this.http.post('/api/auth/logout', null)).catch(() => undefined);
    this.sessionEnded();
  }

  /**
   * Called on logout and when the backend answers 401 (the session expired or was logged out): forgets the session
   * and loads the app again at the login page.
   */
  sessionEnded(): void {
    this.state.set('out');
    this.fields.clear();
    this.page.load('/login');
  }
}
