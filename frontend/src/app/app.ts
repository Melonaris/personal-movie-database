import { Component, computed, effect, inject, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatToolbarModule } from '@angular/material/toolbar';
import { IsActiveMatchOptions, NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { EMPTY, Subject, catchError, filter, switchMap } from 'rxjs';
import { MoreMenuComponent } from './components/more-menu/more-menu.component';
import { AuthService } from './services/auth.service';
import { TaskService } from './services/task.service';

/** The routes the More menu holds; the button is highlighted on them. */
const MORE_ROUTES = ['/trash', '/export', '/import'];

/**
 * The top bar (plan.md → Feature 8): Library, Tasks (with the number of entries with open tasks), More (Trash, Export,
 * Import; `components/more-menu`, review R71) and Logout.
 */
@Component({
  selector: 'app-root',
  imports: [
    RouterOutlet,
    RouterLink,
    RouterLinkActive,
    MatToolbarModule,
    MatButtonModule,
    MoreMenuComponent,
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
