import { InjectionToken } from '@angular/core';

/** The footer's version when the server names none: `npm start`, or a container without `APP_VERSION`. */
export const DEV_VERSION = 'development-SNAPSHOT';

/** The footer's text: "v" only before a number (`1.4.0` → `v1.4.0`, `development-SNAPSHOT` stays as it is). */
export function versionLabel(version: string): string {
  return /^\d/.test(version) ? `v${version}` : version;
}

/** The year the footer shows; computed at runtime, a spec provides a fixed one. */
export const CURRENT_YEAR = new InjectionToken<number>('current year', {
  providedIn: 'root',
  factory: () => new Date().getFullYear(),
});
