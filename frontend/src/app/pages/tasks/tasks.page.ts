import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { catchError, EMPTY, map, Subject, switchMap } from 'rxjs';
import { ClippedTextComponent } from '../../components/clipped-text/clipped-text.component';
import { EntryFormComponent } from '../../components/entry-form/entry-form.component';
import { ItemBadgeComponent } from '../../components/item-badge/item-badge.component';
import { PosterComponent } from '../../components/poster/poster.component';
import { ProgressTrackComponent } from '../../components/progress-track/progress-track.component';
import { EntryRequest, FieldErrors } from '../../models/entry.model';
import { Task, TaskQuery } from '../../models/task.model';
import { FieldService } from '../../services/field.service';
import { TaskService } from '../../services/task.service';
import { failureMessage } from '../../utils/api-error';
import { errorsOf, fieldValuesOf } from '../../utils/field-values';

/**
 * The task inbox: the tasks with their missing fields as chips (the per-field filter bar is gone since step 18; the
 * API keeps its `field` parameter and counts), and a quick-fill mode that shows one task after another with only its
 * missing fields: Save → next, Skip → next. Entries with a TMDB id offer "Refresh from TMDB" (the comparison screen),
 * so TMDB can fill what it knows.
 *
 * The quick-fill walks the task list by position: a task that is done disappears from the list, so the next one moves
 * up to the same position; a skipped task, or a partly answered one still in the list, stays, so the position moves
 * on past it.
 *
 * "Task n of m" counts this run: n = the tasks handled (saved or skipped) + 1, m = handled + the open tasks from the
 * position on. Saving a task that leaves the list or skipping one keeps m; the track fills with the handled tasks, so
 * it starts empty and is full only at the end (review R79).
 */
@Component({
  selector: 'app-tasks-page',
  imports: [
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatPaginatorModule,
    MatTooltipModule,
    ClippedTextComponent,
    EntryFormComponent,
    ItemBadgeComponent,
    PosterComponent,
    ProgressTrackComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './tasks.page.html',
  styleUrl: './tasks.page.scss',
})
export class TasksPage implements OnInit {
  private readonly taskService = inject(TaskService);
  private readonly fieldService = inject(FieldService);

  protected readonly fields = this.fieldService.fields;

  /** The inbox. */
  readonly page = signal(0);
  readonly size = signal(50);
  readonly tasks = signal<Task[]>([]);
  readonly total = signal(0);
  readonly loaded = signal(false);
  readonly error = signal<string | null>(null);

  /** The quick-fill: null = showing the inbox. */
  readonly position = signal<number | null>(null);
  readonly current = signal<Task | null>(null);
  /** The shown task's place in this run: "Task {handled + 1} of {total}"; set together with the task it belongs to. */
  readonly fillProgress = signal<FillProgress>({ handled: 0, total: 0 });
  /** Tasks saved or skipped in this run (reset by `startQuickFill`). */
  private handled = 0;
  /** The first task of the quick-fill, or the next one, is loading (so the end text doesn't flash). */
  readonly fillLoading = signal(false);
  readonly busy = signal(false);
  readonly errors = signal<FieldErrors>({});
  protected readonly currentValues = computed(() => {
    const task = this.current();
    return task ? fieldValuesOf(task.entry) : {};
  });

  /** Inbox and quick-fill loads; `switchMap` drops an older request, so the last one always wins. */
  private readonly inboxRequests = new Subject<TaskQuery>();
  private readonly fillRequests = new Subject<{ position: number; handled: number }>();

  constructor() {
    this.inboxRequests
      .pipe(
        switchMap((query) => this.load(query)),
        takeUntilDestroyed(),
      )
      .subscribe((inbox) => {
        this.tasks.set(inbox.items);
        this.total.set(inbox.total);
        this.loaded.set(true);
      });
    this.fillRequests
      .pipe(
        switchMap(({ position, handled }) =>
          this.load({ page: position, size: 1 }).pipe(map((inbox) => ({ inbox, position, handled }))),
        ),
        takeUntilDestroyed(),
      )
      .subscribe(({ inbox, position, handled }) => {
        this.fillLoading.set(false);
        this.current.set(inbox.items[0] ?? null);
        this.fillProgress.set({ handled, total: handled + Math.max(inbox.total - position, 0) });
        this.errors.set({});
      });
  }

  private load(query: TaskQuery) {
    return this.taskService.list(query).pipe(
      catchError((err: unknown) => {
        this.fillLoading.set(false);
        this.error.set(
          failureMessage(err, this.position() === null ? 'Could not load the tasks.' : 'Could not load the next task.'),
        );
        return EMPTY;
      }),
    );
  }

  ngOnInit(): void {
    this.fieldService.load().subscribe({ error: () => undefined });
    this.reload();
  }

  reload(): void {
    this.error.set(null);
    this.inboxRequests.next({ page: this.page(), size: this.size() });
  }

  onPage(event: PageEvent): void {
    this.page.set(event.pageIndex);
    this.size.set(event.pageSize);
    this.reload();
  }

  protected label(key: string): string {
    return this.fieldService.field(key)?.label ?? key;
  }

  /** The entries whose title is cut in the list (their link carries the tooltip). */
  private readonly cutTitles = signal<ReadonlySet<string>>(new Set());

  protected isCut(id: string): boolean {
    return this.cutTitles().has(id);
  }

  protected setCut(id: string, cut: boolean): void {
    this.cutTitles.update((ids) => {
      const next = new Set(ids);
      if (cut) next.add(id);
      else next.delete(id);
      return next;
    });
  }

  // ---------------------------------------------------------------------------------------------------------------
  // Quick-fill
  // ---------------------------------------------------------------------------------------------------------------

  startQuickFill(): void {
    this.current.set(null);
    this.handled = 0;
    this.showTaskAt(0);
  }

  private showTaskAt(position: number): void {
    this.position.set(position);
    this.error.set(null);
    this.fillLoading.set(true);
    this.fillRequests.next({ position, handled: this.handled });
  }

  /** Saves the answered fields; a task that still misses a field is still in the list, so move past it. */
  save(request: EntryRequest): void {
    const task = this.current();
    const position = this.position();
    if (!task || position === null) {
      return;
    }
    if (Object.keys(request).length === 0) {
      this.skip();
      return;
    }
    this.busy.set(true);
    this.taskService.complete(task.entry.id, request).subscribe({
      next: (left) => {
        this.busy.set(false);
        this.handled++;
        this.showTaskAt(left.missingFields.length > 0 ? position + 1 : position);
      },
      error: (err: unknown) => {
        this.busy.set(false);
        this.errors.set(errorsOf(err));
      },
    });
  }

  skip(): void {
    const position = this.position();
    if (position !== null) {
      this.handled++;
      this.showTaskAt(position + 1);
    }
  }

  stopQuickFill(): void {
    this.position.set(null);
    this.current.set(null);
    this.fillLoading.set(false);
    this.errors.set({});
    this.reload();
  }
}

/** Quick fill's counter: the tasks handled in this run and the run's total (handled + still open from the position). */
interface FillProgress {
  readonly handled: number;
  readonly total: number;
}
