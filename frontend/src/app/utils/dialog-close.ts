import { hasModifierKey } from '@angular/cdk/keycodes';
import { MatDialogRef } from '@angular/material/dialog';

/**
 * The one way a dialog closes from outside its own buttons (docs/plan.md → Feature 20 "Closing dialogs", step 28.16):
 * a click on the backdrop and Escape both go to the dialog's own `attempt`, which closes at once or asks first when
 * closing would lose input or pending work. Material's own closing is switched off (`disableClose`), so the two can't
 * differ. Escape counts only without a modifier and when nothing inside took it (an open menu or list closes itself
 * first: it is the top overlay and gets the key, and a list inside the dialog marks it `defaultPrevented`).
 *
 * Called by the dialog's content (or, for a template dialog, its opener) right after the dialog opened. The ref's
 * streams end when the dialog closes, so nothing has to be unsubscribed. A stand-in ref without the streams (a spec's
 * `{ close }`) is left alone.
 */
export function closeGuard(ref: MatDialogRef<unknown, unknown> | null | undefined, attempt: () => void): void {
  if (!ref) return;
  ref.disableClose = true;
  ref.backdropClick?.().subscribe(() => attempt());
  ref.keydownEvents?.().subscribe((event) => {
    if (event.key !== 'Escape' || hasModifierKey(event) || event.defaultPrevented) return;
    event.preventDefault();
    attempt();
  });
}
