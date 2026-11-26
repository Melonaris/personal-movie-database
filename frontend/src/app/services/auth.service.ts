import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { DestroyRef, Injectable, InjectionToken, computed, inject, signal } from '@angular/core';
import { Observable, catchError, firstValueFrom, map, of, tap } from 'rxjs';
import { markLogin } from '../utils/login-mark';
import { FieldService } from './field.service';
import { PageLoadService } from './page-load.service';

export type LoginResult = 'ok' | 'wrong' | 'limited' | 'error';

/**
 * The channel the open tabs of the app tell each other on that the session changed (null where the browser has no
 * `BroadcastChannel`). Both builds use it, so its name and message say nothing about the session. Specs replace it.
 */
export const SESSION_CHANNEL = new InjectionToken<BroadcastChannel | null>('session channel', {
  providedIn: 'root',
  factory: () => (typeof BroadcastChannel === 'undefined' ? null : new BroadcastChannel('session')),
});

/**
 * Login state. The session token lives in an HttpOnly cookie that JavaScript can't read; the frontend only knows
 * whether it is logged in, never which password was used. When the session changes (login, logout, a 401) the app is
 * loaded again, so the server serves the build that belongs to the new session, and the other open tabs are told, so
 * they load their page again too (they share the cookie; review R52).
 *
 * No reload loops: only the tab where the session changed tells the others (a login, or the end of the session this
 * page had confirmed), and a page that is already being replaced (its own change, or a message from another tab)
 * neither tells anyone nor loads again. A tab loaded again because of a message tells no one about a 401 until it has
 * confirmed a session of its own.
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly fields = inject(FieldService);
  private readonly page = inject(PageLoadService);
  private readonly channel = inject(SESSION_CHANNEL);
  private readonly state = signal<'unknown' | 'in' | 'out'>('unknown');
  /** True once this page started loading another one. */
  private leaving = false;

  readonly loggedIn = computed(() => this.state() === 'in');
  readonly checked = computed(() => this.state() !== 'unknown');

  constructor() {
    const channel = this.channel;
    if (channel) {
      channel.onmessage = () => this.changedElsewhere();
      inject(DestroyRef).onDestroy(() => channel.close());
    }
  }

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
    this.tellOtherTabs();
    markLogin(); // the new page asks for the ranking's login rounds (step 23.8)
    this.leave('/');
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
    const confirmed = this.state() === 'in';
    this.state.set('out');
    this.fields.clear();
    if (this.leaving) {
      return;
    }
    if (confirmed) {
      this.tellOtherTabs();
    }
    this.leave('/login');
  }

  /**
   * A page of this app failed to load after the tab had shown one (review R53): its file is gone for this session
   * (the session ended without a message from another tab, e.g. it expired) or for this version of the app. Loads the
   * current page again, so the server serves the build of the session there is now; once per page.
   */
  pageFailedToLoad(): void {
    this.changedElsewhere();
  }

  /** Another tab logged in or out, or its session ended: this page belongs to the previous session. */
  private changedElsewhere(): void {
    if (this.leaving) {
      return;
    }
    this.leaving = true;
    this.page.reload();
  }

  private tellOtherTabs(): void {
    this.channel?.postMessage('changed');
  }

  private leave(url: string): void {
    this.leaving = true;
    this.page.load(url);
  }
}
