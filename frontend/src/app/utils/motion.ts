/** Whether the user asked for reduced motion (false where the browser can't tell). */
export function prefersReducedMotion(view: Window | null | undefined = globalThis.window): boolean {
  return typeof view?.matchMedia === 'function' && view.matchMedia('(prefers-reduced-motion: reduce)').matches;
}
