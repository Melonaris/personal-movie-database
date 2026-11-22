import { DOCUMENT } from '@angular/common';
import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { ApplicationConfig, inject, provideBrowserGlobalErrorListeners } from '@angular/core';
import { AnimationsConfig, MATERIAL_ANIMATIONS } from '@angular/material/core';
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

/**
 * Material's own animations are off when the user asks for reduced motion (step 18.3; the app's own effects follow
 * the motion tokens of styles/_motion.scss). Checked once, when the app starts.
 */
function materialAnimations(): AnimationsConfig {
  const view = inject(DOCUMENT).defaultView;
  const reduce = typeof view?.matchMedia === 'function' && view.matchMedia('(prefers-reduced-motion: reduce)').matches;
  return { animationsDisabled: reduce };
}

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withNavigationErrorHandler(onNavigationError)),
    provideHttpClient(withFetch(), withInterceptors([authInterceptor])),
    { provide: MATERIAL_ANIMATIONS, useFactory: materialAnimations },
  ]
};
