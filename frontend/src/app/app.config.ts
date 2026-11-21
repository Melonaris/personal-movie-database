import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { ApplicationConfig, inject, provideBrowserGlobalErrorListeners } from '@angular/core';
import { Router, provideRouter, withNavigationErrorHandler } from '@angular/router';
import { routes } from './app.routes';
import { authInterceptor } from './interceptors/auth.interceptor';
import { AuthService } from './services/auth.service';

/**
 * A navigation failed, typically because a page's lazily loaded file is gone for the current session (review R53).
 * Only after this page has shown a route: if a freshly loaded page fails at once, loading it again would fail the
 * same way, so the router's usual error stands and there is no loop across page loads.
 */
function onNavigationError(): void {
  if (inject(Router).navigated) {
    inject(AuthService).pageFailedToLoad();
  }
}

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withNavigationErrorHandler(onNavigationError)),
    provideHttpClient(withFetch(), withInterceptors([authInterceptor])),
  ]
};
