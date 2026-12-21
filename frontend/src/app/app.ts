import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatToolbarModule } from '@angular/material/toolbar';
import { IsActiveMatchOptions, NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { EMPTY, Subject, catchError, filter, map, switchMap } from 'rxjs';
import { MoreMenuComponent } from './components/more-menu/more-menu.component';
import type { MoreStart } from './components/more-menu/more-menu.component';
import { SessionActionsComponent } from './components/session-actions/session-actions.component';
import { ShellExtrasComponent } from './components/shell-extras/shell-extras.component';
import { PersonService } from './services/person.service';
import { RankingOverlayService } from './services/ranking-overlay.service';
import { ShellExtrasService } from './services/shell-extras.service';
import { TaskService } from './services/task.service';
import { VersionService } from './services/version.service';
import { CURRENT_YEAR, versionLabel } from './utils/app-info';
import { takeFirstVisitToday } from './utils/daily-visit';
import { FILM_SLATE_PATH } from './utils/film-slate';

/** The routes the More menu holds; the button is highlighted on them. */
const MORE_ROUTES = ['/collections', '/studios', '/trash', '/export', '/import'];

/**
 * The top bar (plan.md → Feature 8): Library, Actors (step 22), Tasks (with the number of open tasks: entries that need
 * input plus actors that need a picture, step 25),
 * More (Collections, Studios & Networks, Trash, Export, Import; `components/more-menu`, review R71) and Logout (`components/session-actions`). The More menu is deferred (review R97):
 * until it has loaded, a stand-in button that looks the same holds its place and remembers what happened to it
 * (`moreEarly`). On the day's first visit (`utils/daily-visit`) it opens the ranking's daily rounds (step 23.8:
 * up to 3 while the list is in build-up, ranking-spec 14.1); the pages load their scores again when they close.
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
    MoreMenuComponent,
    SessionActionsComponent,
    ShellExtrasComponent,
  ],
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App {
  private readonly router = inject(Router);
  private readonly tasks = inject(TaskService);
  private readonly people = inject(PersonService);
  private readonly extras = inject(ShellExtrasService);
  private readonly rankingOverlay = inject(RankingOverlayService);

  /** The running app's version for the footer; empty until the server has answered. */
  protected readonly version = toSignal(inject(VersionService).current().pipe(map(versionLabel)), { initialValue: '' });
  protected readonly year = inject(CURRENT_YEAR);
  protected readonly logoPath = FILM_SLATE_PATH;
  /** The number of entries with open tasks (the same session-filtered data as the Tasks page). */
  readonly taskCount = signal(0);
  /** The number of actors that need a picture (step 25, the Tasks page's actor section). */
  readonly actorTaskCount = signal(0);
  /** The badge: both kinds of tasks together; 0 = no badge. */
  protected readonly badgeCount = computed(() => this.taskCount() + this.actorTaskCount());
  /** What the badge says to a screen reader: ", 3 entries need input, 4 actors need a picture". */
  protected readonly badgeText = computed(() => {
    const parts: string[] = [];
    const entries = this.taskCount();
    const actors = this.actorTaskCount();
    if (entries) parts.push(`${entries} ${entries === 1 ? 'entry needs' : 'entries need'} input`);
    if (actors) parts.push(`${actors} ${actors === 1 ? 'actor needs' : 'actors need'} a picture`);
    return parts.join(', ');
  });
  /** Counts the finished navigations to another path, so the badge is loaded again after each one. */
  private readonly navigations = signal(0);
  private readonly url = signal(this.router.url);
  /** More is highlighted while Studios & Networks, Trash, Export or Import is the active route. */
  protected readonly moreActive = computed(() => {
    const path = pathOf(this.url());
    return MORE_ROUTES.some((r) => path === r || path.startsWith(`${r}/`));
  });
  /** Hover, focus and a click on the stand-in More before the menu loaded; the menu replays them once (R97). */
  protected readonly moreEarly = signal<MoreStart>({ hovered: false, focused: false, opened: null });

  /** Library is the path `/` alone; its query (filter, sort, page, typed title) and fragment don't matter (R78). */
  protected readonly libraryActive: IsActiveMatchOptions = {
    paths: 'exact',
    queryParams: 'ignored',
    fragment: 'ignored',
    matrixParams: 'ignored',
  };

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
    this.countRequests
      .pipe(
        switchMap(() => this.people.pictureTasks(0, 1).pipe(catchError(() => EMPTY))),
        takeUntilDestroyed(),
      )
      .subscribe((page) => this.actorTaskCount.set(page.total));
    // at the start and after every navigation to another path (a quick fill, an add or an import shows up when the page
    // is left)
    effect(() => {
      this.navigations();
      untracked(() => this.countRequests.next());
    });
    // the ranking's daily rounds (step 23.8)
    if (takeFirstVisitToday()) void this.rankingOverlay.openDaily();
  }

  /**
   * Records an event of the stand-in More. Leaving it only counts while it is still there: the swap to the real menu
   * removes it under the pointer and the focus, which must not read as "left".
   */
  protected earlyMore(event: Event): void {
    const button = event.currentTarget as HTMLElement;
    const mouse = (event as PointerEvent).pointerType === 'mouse';
    const later = (change: Partial<MoreStart>) =>
      setTimeout(() => {
        if (button.isConnected) this.moreEarly.update((s) => ({ ...s, ...change }));
      });
    switch (event.type) {
      case 'pointerenter':
        if (mouse) this.moreEarly.update((s) => ({ ...s, hovered: true }));
        break;
      case 'pointerleave':
        if (mouse) later({ hovered: false });
        break;
      case 'focus':
        this.moreEarly.update((s) => ({ ...s, focused: true }));
        break;
      case 'blur':
        later({ focused: false });
        break;
      case 'click':
        this.moreEarly.update((s) => ({ ...s, opened: (event as MouseEvent).detail > 0 ? 'mouse' : 'keyboard' }));
        break;
    }
  }

  /** Runs what the top bar's slot (`app-shell-extras`) emits; the component itself never calls a service. */
  protected runExtra(id: string): void {
    void this.extras.run(id);
  }
}

/** The path part of a router URL, without the query and the fragment. */
function pathOf(url: string): string {
  return url.split(/[?#]/)[0];
}
