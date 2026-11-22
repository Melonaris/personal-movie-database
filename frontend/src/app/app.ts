import { Component, DestroyRef, ElementRef, computed, effect, inject, signal, untracked, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule, MatMenuTrigger } from '@angular/material/menu';
import { MatToolbarModule } from '@angular/material/toolbar';
import { IsActiveMatchOptions, NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { EMPTY, Subject, catchError, filter, switchMap } from 'rxjs';
import { AuthService } from './services/auth.service';
import { TaskService } from './services/task.service';

/** How long the More menu stays open after the pointer left the button and the menu. */
export const HOVER_CLOSE_MS = 200;

/** The routes the More menu holds; the button is highlighted on them. */
const MORE_ROUTES = ['/trash', '/export', '/import'];

/**
 * The top bar (plan.md → Feature 8): Library, Tasks (with the number of entries with open tasks), More (Trash, Export,
 * Import) and Logout. More is a Material menu: it opens on click, tap and keyboard like any Material menu, and also
 * while a mouse hovers over it.
 */
@Component({
  selector: 'app-root',
  imports: [
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    MatToolbarModule,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
  ],
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly tasks = inject(TaskService);

  protected readonly loggedIn = this.auth.loggedIn;
  /** The number of entries with open tasks (the same session-filtered data as the Tasks page); 0 = no badge. */
  readonly taskCount = signal(0);
  /** Counts the finished navigations to another path, so the badge is loaded again after each one. */
  private readonly navigations = signal(0);
  private readonly url = signal(this.router.url);
  /** More is highlighted while Trash, Export or Import is the active route. */
  protected readonly moreActive = computed(() => {
    const path = pathOf(this.url());
    return MORE_ROUTES.some((r) => path === r || path.startsWith(`${r}/`));
  });
  /** Library is the path `/` alone; its query (filter, sort, page, typed title) and fragment don't matter (R78). */
  protected readonly libraryActive: IsActiveMatchOptions = {
    paths: 'exact',
    queryParams: 'ignored',
    fragment: 'ignored',
    matrixParams: 'ignored',
  };
  protected readonly more = viewChild(MatMenuTrigger);
  private readonly moreButton = viewChild(MatMenuTrigger, { read: ElementRef });
  /** The menu was opened by a hover and has not been clicked since. */
  private hoverOpened = false;
  private guarded: HTMLElement | null = null;
  private closeTimer: ReturnType<typeof setTimeout> | undefined;

  /** Loads of the count go through here; `switchMap` drops an older one. */
  private readonly countRequests = new Subject<void>();

  constructor() {
    this.router.events
      .pipe(
        filter((e): e is NavigationEnd => e instanceof NavigationEnd),
        takeUntilDestroyed(),
      )
      .subscribe((e) => {
        const previous = pathOf(this.url());
        this.url.set(e.urlAfterRedirects);
        // the library keeps its state in the query (every filter, page and typing pause navigates), which cannot
        // change the count: only a change of the path counts (review R67)
        if (pathOf(e.urlAfterRedirects) !== previous) this.navigations.update((n) => n + 1);
      });
    this.countRequests
      .pipe(
        switchMap(() => this.tasks.list({ size: 1 }).pipe(catchError(() => EMPTY))),
        takeUntilDestroyed(),
      )
      .subscribe((inbox) => this.taskCount.set(inbox.total));
    // after login and after every navigation to another path (a quick fill, an add or an import shows up when the
    // page is left)
    effect(() => {
      this.navigations();
      if (this.loggedIn()) {
        untracked(() => this.countRequests.next());
      } else {
        untracked(() => this.taskCount.set(0));
      }
    });
    // the click that follows a hover must not close the menu the hover just opened (Material's click toggles)
    effect(() => {
      const button = this.moreButton()?.nativeElement as HTMLElement | undefined;
      if (button && button !== this.guarded) {
        this.guarded = button;
        button.addEventListener('click', this.clickGuard, true);
      }
    });
    inject(DestroyRef).onDestroy(() => {
      clearTimeout(this.closeTimer);
      this.unwatchOutside();
    });
  }

  /** A mouse pointer over More opens the menu (touch and pen only click / tap). */
  protected hoverOpen(event: Event): void {
    if (!isMouse(event)) return;
    clearTimeout(this.closeTimer);
    const trigger = this.more();
    if (trigger && !trigger.menuOpen) {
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
    const trigger = this.more();
    if (trigger && inMore(event.target)) trigger.restoreFocus = true;
  };

  /** The pointer left More or the menu: it closes after a short pause unless the pointer comes back to either. */
  protected hoverLeave(event: Event): void {
    if (!isMouse(event)) return;
    clearTimeout(this.closeTimer);
    this.closeTimer = setTimeout(() => this.more()?.closeMenu(), HOVER_CLOSE_MS);
  }

  /**
   * The menu has no backdrop (a backdrop would cover the button the moment a hover opens it, and the pointer would
   * "leave" it at once), so a press anywhere else closes it here.
   */
  private readonly outside = (event: Event): void => {
    const target = event.target as Element | null;
    if (inMore(target)) return;
    this.more()?.closeMenu();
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
    const trigger = this.more();
    if (trigger) trigger.restoreFocus = true;
  }

  /** Logs out; the app is then loaded again at the login page. */
  protected async logout(): Promise<void> {
    await this.auth.logout();
  }
}

/** The path part of a router URL, without the query and the fragment. */
function pathOf(url: string): string {
  return url.split(/[?#]/)[0];
}

/** The node is More or inside its menu. */
function inMore(node: EventTarget | Element | null): boolean {
  return node instanceof Element && node.closest('.mat-mdc-menu-panel, .nav-more') !== null;
}

function isMouse(event: Event): boolean {
  return (event as PointerEvent).pointerType === 'mouse';
}
