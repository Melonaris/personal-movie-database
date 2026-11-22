import { DestroyRef, ElementRef, Signal, inject, signal } from '@angular/core';

/**
 * The picture on request in the actor suggestions (review R55b, plan.md → Feature 5 "Pictures by URL"): which row's
 * thumbnail is open (one at a time) and the keys of the suggestion input. Used by the components that render actor
 * suggestions (`cast-add`, `query-condition`); each row's icon is `components/suggestion-picture`.
 */
export interface SuggestionPictures {
  /** The id of the actor whose thumbnail is open, or null. */
  readonly open: Signal<string | null>;
  /** The icon of this actor's row was clicked: opens its thumbnail and closes any other, or closes it. */
  toggle(id: string): void;
  /** Closes the open thumbnail (when the list closes or the user types). */
  close(): void;
}

/** The class of a row's clickable picture icon (`components/suggestion-picture`). */
export const PICTURE_BUTTON = 'suggestion-picture-button';

/**
 * Call in a field initializer of the component whose template has the suggestion input (an injection context). It
 * listens to keydown in the component's own element, in the capture phase, so it runs before the autocomplete's own
 * handling on the input:
 *  - Escape while a thumbnail is open closes only the thumbnail; the list stays open, and the next Escape closes it as
 *    before.
 *  - Tab (without modifiers) while the list is open and a row is highlighted (with the arrow keys) whose actor has a
 *    picture URL moves the focus to that row's picture icon and keeps the list open. Otherwise Tab does what it did
 *    before (the list closes and the focus moves on), so tabbing through the form is unchanged.
 * Every other key (the arrow keys, Enter, Escape without an open thumbnail) is left to the autocomplete.
 */
export function suggestionPictures(): SuggestionPictures {
  const open = signal<string | null>(null);
  const host = inject<ElementRef<HTMLElement>>(ElementRef).nativeElement;
  const onKeydown = (event: KeyboardEvent) => {
    const input = event.target as HTMLElement;
    if (input.getAttribute('role') !== 'combobox' || hasModifier(event)) {
      return;
    }
    if (event.key === 'Escape' && open() !== null) {
      open.set(null);
      stop(event);
    } else if (event.key === 'Tab' && !event.shiftKey && input.getAttribute('aria-expanded') === 'true') {
      const active = input.getAttribute('aria-activedescendant');
      const button = active ? document.getElementById(active)?.querySelector<HTMLElement>(`button.${PICTURE_BUTTON}`) : null;
      if (button) {
        stop(event);
        button.focus();
      }
    }
  };
  host.addEventListener('keydown', onKeydown, true);
  inject(DestroyRef).onDestroy(() => host.removeEventListener('keydown', onKeydown, true));
  return {
    open: open.asReadonly(),
    toggle: (id) => open.update((current) => (current === id ? null : id)),
    close: () => open.set(null),
  };
}

/**
 * Moves the focus from a row's picture icon back to the suggestion input that owns the list (the input names the
 * list in `aria-controls`); the list stays open.
 */
export function focusSuggestionInput(fromRow: HTMLElement): void {
  const list = fromRow.closest<HTMLElement>('[role="listbox"]');
  if (list?.id) {
    [...document.querySelectorAll<HTMLElement>('[aria-controls]')]
      .find((input) => input.getAttribute('aria-controls') === list.id)
      ?.focus();
  }
}

function hasModifier(event: KeyboardEvent): boolean {
  return event.altKey || event.ctrlKey || event.metaKey;
}

function stop(event: Event): void {
  event.preventDefault();
  event.stopPropagation();
}
