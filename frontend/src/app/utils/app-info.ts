import { InjectionToken } from '@angular/core';
import { version } from '../../../package.json';

/** The application version: the "version" of `frontend/package.json` (the one source; a release bumps it there). */
export const APP_VERSION: string = version;

/** The year the footer shows; computed at runtime, a spec provides a fixed one. */
export const CURRENT_YEAR = new InjectionToken<number>('current year', {
  providedIn: 'root',
  factory: () => new Date().getFullYear(),
});
