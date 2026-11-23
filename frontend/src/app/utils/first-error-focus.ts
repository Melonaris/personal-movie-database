const FOCUSABLE = [
  'input:not([disabled]):not([type=hidden])',
  'textarea:not([disabled])',
  'select:not([disabled])',
  'button:not([disabled])',
  'a[href]',
  '[tabindex]',
]
  .map((s) => `${s}:not([tabindex="-1"])`)
  .join(', ');

/**
 * After a refused Next / Create / Save (review R86): moves the focus, and with it the view, to the first row with an
 * error (`[data-error-for]` under the row): its invalid input if it marks one, else the row's first focusable element.
 * Returns whether something got the focus.
 */
export function focusFirstError(root: HTMLElement): boolean {
  const row = root.querySelector('[data-error-for]')?.closest('.row');
  if (!row) {
    return false;
  }
  const invalid = [...row.querySelectorAll<HTMLElement>('[aria-invalid="true"]')].find((e) => e.matches(FOCUSABLE));
  const target = invalid ?? row.querySelector<HTMLElement>(FOCUSABLE);
  target?.focus({ preventScroll: false });
  return !!target;
}
