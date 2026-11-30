import { ActivatedRouteSnapshot, BaseRouteReuseStrategy, Params } from '@angular/router';

/** The route data flag of a page that is made afresh when its route parameters change (see {@link AppRouteReuseStrategy}). */
export const REMOUNT_ON_PARAM_CHANGE = 'remountOnParamChange';

/**
 * Angular keeps a page when only its route parameters change (`/entries/a` → `/entries/b`), so a page that reads its
 * id once would go on showing the old one. A route whose data has {@link REMOUNT_ON_PARAM_CHANGE} gets a new page
 * instead (step 33: the entry page, which the Similar tab's Open in library leaves for another entry). Everything else
 * is Angular's default (a change of the query parameters alone keeps the page).
 */
export class AppRouteReuseStrategy extends BaseRouteReuseStrategy {
  override shouldReuseRoute(future: ActivatedRouteSnapshot, curr: ActivatedRouteSnapshot): boolean {
    if (!super.shouldReuseRoute(future, curr)) return false;
    return !future.data[REMOUNT_ON_PARAM_CHANGE] || sameParams(future.params, curr.params);
  }
}

function sameParams(a: Params, b: Params): boolean {
  const keys = Object.keys(a);
  return keys.length === Object.keys(b).length && keys.every((k) => a[k] === b[k]);
}
