import type { FocusOrigin } from '@angular/cdk/a11y';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  afterNextRender,
  effect,
  inject,
  input,
  viewChild,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule, MatMenuTrigger } from '@angular/material/menu';
import { RouterLink } from '@angular/router';

/** How long the More menu stays open after the pointer left the button and the menu. */
export const HOVER_CLOSE_MS = 200;

/**
 * What happened to the shell's stand-in More before this deferred menu loaded (review R97): the pointer is over it, it
 * has the focus, it was clicked (by mouse, or by the keyboard: a click without a position).
 */
export interface MoreStart {
  hovered: boolean;
  focused: boolean;
  opened: 'mouse' | 'keyboard' | null;
}

/**
 * More in the top bar (plan.md → Feature 8): a Material menu with Collections, Studios & Networks, Trash, Export and Import. It opens on click, tap and
 * keyboard like any Material menu, and also while a mouse hovers over it, without moving the keyboard focus (R66).
 * Inputs only (review R71): the shell says whether one of its routes is active. The shell loads it with `@defer`
 * (review R97) and hands over what happened to its stand-in (`start`), which is replayed once after the first render.
 */
@Component({
  selector: 'app-more-menu',
  imports: [RouterLink, MatButtonModule, MatIconModule, MatMenuModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './more-menu.component.html',
  styleUrl: './more-menu.component.scss',
})
export class MoreMenuComponent {
  /** Trash, Export or Import is the active route: More is highlighted. */
  readonly active = input(false);
  /** The stand-in's state when this menu replaced it; read once. */
  readonly start = input<MoreStart | null>(null);

  protected readonly more = viewChild.required(MatMenuTrigger);
  private readonly moreButton = viewChild.required(MatMenuTrigger, { read: ElementRef });
  /** The menu was opened by a hover and has not been clicked since. */
  private hoverOpened = false;
  private guarded: HTMLElement | null = null;
  private closeTimer: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    // the click that follows a hover must not close the menu the hover just opened (Material's click toggles)
    effect(() => {
      const button = this.moreButton().nativeElement as HTMLElement;
      if (button !== this.guarded) {
        this.guarded?.removeEventListener('click', this.clickGuard, true);
        this.guarded = button;
        button.addEventListener('click', this.clickGuard, true);
      }
    });
    inject(DestroyRef).onDestroy(() => {
      clearTimeout(this.closeTimer);
      this.guarded?.removeEventListener('click', this.clickGuard, true);
      this.unwatchOutside();
    });
    afterNextRender(() => this.replay(this.start()));
  }

  /**
   * Carries on from the stand-in: the focus moves onto the real More; a click opens the menu as a click here would (a
   * mouse click like a hover followed by the click, the keyboard's with the first item focused); a pointer still over
   * it opens the menu like a hover.
   */
  private replay(start: MoreStart | null): void {
    if (!start) return;
    const trigger = this.more();
    if (start.focused || start.opened) (this.moreButton().nativeElement as HTMLElement).focus();
    if (start.opened === 'keyboard') {
      this.openFrom(trigger, 'keyboard');
    } else if (start.opened === 'mouse') {
      this.openKeepingFocus(trigger);
      trigger.restoreFocus = true;
    } else if (start.hovered) {
      this.openByHover(trigger);
    }
  }

  /** Opens the menu with its first item focused for the given origin (Material's own keyboard open). */
  private openFrom(trigger: MatMenuTrigger, origin: FocusOrigin): void {
    const menu = trigger.menu;
    if (!menu) return;
    const focusFirstItem = menu.focusFirstItem;
    menu.focusFirstItem = () => focusFirstItem.call(menu, origin);
    try {
      trigger.openMenu();
    } finally {
      menu.focusFirstItem = focusFirstItem;
    }
  }

  /** A mouse pointer over More opens the menu (touch and pen only click / tap). */
  protected hoverOpen(event: Event): void {
    if (!isMouse(event)) return;
    clearTimeout(this.closeTimer);
    this.openByHover(this.more());
  }

  private openByHover(trigger: MatMenuTrigger): void {
    if (!trigger.menuOpen) {
      if (inMore(document.activeElement)) {
        trigger.openMenu();
      } else {
        this.openKeepingFocus(trigger);
      }
      this.hoverOpened = true;
    }
  }

  /**
   * Opens the menu without moving the keyboard focus (R66): Material's `openMenu()` always focuses the first item, and
   * closing gives the focus to More. A hover is a pointer convenience, so whatever had the focus (a field the user types
   * in, or nothing) keeps it; only once the focus goes into the menu or onto More does Material's restore apply again.
   */
  private openKeepingFocus(trigger: MatMenuTrigger): void {
    const menu = trigger.menu;
    if (!menu) return;
    const focusFirstItem = menu.focusFirstItem;
    menu.focusFirstItem = () => undefined;
    try {
      trigger.openMenu();
    } finally {
      menu.focusFirstItem = focusFirstItem;
    }
    trigger.restoreFocus = false;
  }

  /** The focus went onto More or into the menu: closing returns it to More again, as Material does. */
  private readonly focusIn = (event: FocusEvent): void => {
    if (inMore(event.target)) this.more().restoreFocus = true;
  };

  /** The pointer left More or the menu: it closes after a short pause unless the pointer comes back to either. */
  protected hoverLeave(event: Event): void {
    if (!isMouse(event)) return;
    clearTimeout(this.closeTimer);
    this.closeTimer = setTimeout(() => this.more().closeMenu(), HOVER_CLOSE_MS);
  }

  /**
   * The menu has no backdrop (a backdrop would cover the button the moment a hover opens it, and the pointer would
   * "leave" it at once), so a press anywhere else closes it here.
   */
  private readonly outside = (event: Event): void => {
    const target = event.target as Element | null;
    if (inMore(target)) return;
    this.more().closeMenu();
  };

  protected watchOutside(): void {
    document.addEventListener('pointerdown', this.outside, true);
    document.addEventListener('focusin', this.focusIn, true);
  }

  /** A real click (not the keyboard's, which has no position) on a menu a hover opened keeps it open, once. */
  private readonly clickGuard = (event: MouseEvent): void => {
    if (this.hoverOpened && event.detail > 0) event.stopImmediatePropagation();
    this.hoverOpened = false;
  };

  protected unwatchOutside(): void {
    this.hoverOpened = false;
    document.removeEventListener('pointerdown', this.outside, true);
    document.removeEventListener('focusin', this.focusIn, true);
    this.more().restoreFocus = true;
  }
}

/** The node is More or inside its menu. */
function inMore(node: EventTarget | Element | null): boolean {
  return node instanceof Element && node.closest('.mat-mdc-menu-panel, .nav-more') !== null;
}

function isMouse(event: Event): boolean {
  return (event as PointerEvent).pointerType === 'mouse';
}
