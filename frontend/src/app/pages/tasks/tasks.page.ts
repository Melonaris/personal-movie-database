import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatButtonToggleModule } from '@angular/material/button-toggle';
import { MatListModule } from '@angular/material/list';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { RouterLink } from '@angular/router';
import { catchError, EMPTY, Subject, switchMap } from 'rxjs';
import { EntryFormComponent } from '../../components/entry-form/entry-form.component';
import { HiddenIconComponent } from '../../components/hidden-icon/hidden-icon.component';
import { EntryRequest, FieldErrors } from '../../models/entry.model';
import { Task, TaskFieldCount, TaskQuery } from '../../models/task.model';
import { FieldService } from '../../services/field.service';
import { TaskService } from '../../services/task.service';
import { failureMessage } from '../../utils/api-error';
import { errorsOf, fieldValuesOf } from '../../utils/field-values';

/**
 * The task inbox: how many entries miss each field (a field filters the list), the tasks with their missing fields,
 * and a quick-fill mode that shows one task after another with only its missing fields: Save → next, Skip → next.
 * Entries with a TMDB id offer "Refresh from TMDB" (the comparison screen), so TMDB can fill what it knows.
 *
 * The quick-fill walks the task list by position: a task that is done disappears from the list, so the next one moves
 * up to the same position; a skipped task, or a partly answered one still in the (filtered) list, stays, so the position
 * moves on past it.
 */
@Component({
  selector: 'app-tasks-page',
  imports: [
    RouterLink,
    MatButtonModule,
    MatButtonToggleModule,
    MatListModule,
    MatPaginatorModule,
    EntryFormComponent,
    HiddenIconComponent,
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
  readonly field = signal<string | null>(null);
  readonly page = signal(0);
  readonly size = signal(50);
  readonly counts = signal<TaskFieldCount[]>([]);
  readonly tasks = signal<Task[]>([]);
  readonly total = signal(0);
  readonly loaded = signal(false);
  readonly error = signal<string | null>(null);

  /** The quick-fill: null = showing the inbox. */
  readonly position = signal<number | null>(null);
  readonly current = signal<Task | null>(null);
  /** Open tasks in the quick-fill's list, including skipped ones (they keep their positions). */
  readonly fillTotal = signal(0);
  readonly busy = signal(false);
  readonly errors = signal<FieldErrors>({});
  protected readonly currentValues = computed(() => {
    const task = this.current();
    return task ? fieldValuesOf(task.entry) : {};
  });

  /** Inbox and quick-fill loads; `switchMap` drops an older request, so the last one always wins. */
  private readonly inboxRequests = new Subject<TaskQuery>();
  private readonly fillRequests = new Subject<TaskQuery>();

  constructor() {
    this.inboxRequests
      .pipe(
        switchMap((query) => this.load(query)),
        takeUntilDestroyed(),
      )
      .subscribe((inbox) => {
        this.counts.set(inbox.fields);
        this.tasks.set(inbox.items);
        this.total.set(inbox.total);
        this.loaded.set(true);
      });
    this.fillRequests
      .pipe(
        switchMap((query) => this.load(query)),
        takeUntilDestroyed(),
      )
      .subscribe((inbox) => {
        this.current.set(inbox.items[0] ?? null);
        this.fillTotal.set(inbox.total);
        this.errors.set({});
      });
  }

  private load(query: TaskQuery) {
    return this.taskService.list(query).pipe(
      catchError((err: unknown) => {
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
    this.inboxRequests.next({ field: this.field(), page: this.page(), size: this.size() });
  }

  setField(key: string | null): void {
    this.field.set(key);
    this.page.set(0);
    this.reload();
  }

  onPage(event: PageEvent): void {
    this.page.set(event.pageIndex);
    this.size.set(event.pageSize);
    this.reload();
  }

  protected label(key: string): string {
    return this.fieldService.field(key)?.label ?? key;
  }

  protected missingText(task: Task): string {
    return task.missingFields.map((k) => this.label(k)).join(', ');
  }

  // ---------------------------------------------------------------------------------------------------------------
  // Quick-fill
  // ---------------------------------------------------------------------------------------------------------------

  startQuickFill(): void {
    this.current.set(null);
    this.showTaskAt(0);
  }

  private showTaskAt(position: number): void {
    this.position.set(position);
    this.error.set(null);
    this.fillRequests.next({ field: this.field(), page: position, size: 1 });
  }

  /**
   * Saves the answered fields; a task that is still in the list stays, so move past it. With a field filter, the
   * task stays only while it still misses that field; without one, while it misses any field.
   */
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
        const field = this.field();
        const stays = field ? left.missingFields.includes(field) : left.missingFields.length > 0;
        this.showTaskAt(stays ? position + 1 : position);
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
      this.showTaskAt(position + 1);
    }
  }

  stopQuickFill(): void {
    this.position.set(null);
    this.current.set(null);
    this.errors.set({});
    this.reload();
  }
}
