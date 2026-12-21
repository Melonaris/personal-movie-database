import { DOCUMENT } from '@angular/common';
import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { ApplicationConfig, inject, provideBrowserGlobalErrorListeners } from '@angular/core';
import { AnimationsConfig, MATERIAL_ANIMATIONS } from '@angular/material/core';
import { RouteReuseStrategy, Router, TitleStrategy, provideRouter, withNavigationErrorHandler } from '@angular/router';
import { AppRouteReuseStrategy } from './app.route-reuse';
import { routes } from './app.routes';
import { sessionInterceptor } from './interceptors/session.interceptor';
import { SessionService } from './services/session.service';
import { AppTitleStrategy } from './services/app-title.strategy';
import { prefersReducedMotion } from './utils/motion';

/**
 * A navigation failed, typically because a page's lazily loaded file is gone for the current session (review R53).
 * Only after this page has shown a route: if a freshly loaded page fails at once, loading it again would fail the
 * same way, so the router's usual error stands and there is no loop across page loads.
 */
function onNavigationError(): void {
  if (inject(Router).navigated) {
    inject(SessionService).pageFailedToLoad();
  }
}

/**
 * Material's own animations are off when the user asks for reduced motion (step 18.3; the app's own effects follow
 * the motion tokens of styles/_motion.scss). Checked once, when the app starts.
 */
function materialAnimations(): AnimationsConfig {
  return { animationsDisabled: prefersReducedMotion(inject(DOCUMENT).defaultView) };
}

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withNavigationErrorHandler(onNavigationError)),
    // step 33: a route can ask for a new page when its parameters change (the entry page)
    { provide: RouteReuseStrategy, useClass: AppRouteReuseStrategy },
    { provide: TitleStrategy, useExisting: AppTitleStrategy },
    provideHttpClient(withFetch(), withInterceptors([sessionInterceptor])),
    { provide: MATERIAL_ANIMATIONS, useFactory: materialAnimations },
  ]
};
