import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, catchError, firstValueFrom, map, of, tap } from 'rxjs';
import { FieldService } from './field.service';

export type LoginResult = 'ok' | 'wrong' | 'limited' | 'error';

/**
 * Login state. The session token lives in an HttpOnly cookie that JavaScript can't read; the frontend only knows
 * whether it is logged in, never which password was used. (Full mode is only visible in the data: full-mode responses
 * carry `hidden` properties and the `hidden` field.)
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly fields = inject(FieldService);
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

  async login(password: string): Promise<LoginResult> {
    // whatever the previous session loaded is not this session's
    this.fields.clear();
    try {
      await firstValueFrom(this.http.post('/api/auth/login', { password }));
    } catch (e) {
      const status = e instanceof HttpErrorResponse ? e.status : 0;
      return status === 401 ? 'wrong' : status === 429 ? 'limited' : 'error';
    }
    this.state.set('in');
    // the field list depends on the session
    await firstValueFrom(this.fields.reload()).catch(() => undefined);
    return 'ok';
  }

  async logout(): Promise<void> {
    await firstValueFrom(this.http.post('/api/auth/logout', null)).catch(() => undefined);
    this.markLoggedOut();
  }

  /** Called on logout and when the backend answers 401: the session expired or was logged out. */
  markLoggedOut(): void {
    this.state.set('out');
    this.fields.clear();
  }
}
