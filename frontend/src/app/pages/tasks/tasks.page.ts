import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  ElementRef,
  inject,
  Injector,
  OnInit,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatPaginatorModule, PageEvent } from '@angular/material/paginator';
import { MatSnackBar } from '@angular/material/snack-bar';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { catchError, EMPTY, map, Subject, switchMap } from 'rxjs';
import { ActorPictureTasksComponent } from '../../components/actor-picture-tasks/actor-picture-tasks.component';
import { ClippedTextComponent } from '../../components/clipped-text/clipped-text.component';
import { EntryFormComponent } from '../../components/entry-form/entry-form.component';
import { ItemBadgeComponent } from '../../components/item-badge/item-badge.component';
import {
  PictureDialogComponent,
  PictureDialogData,
  pictureDialogHeading,
} from '../../components/picture-dialog/picture-dialog.component';
import { PosterComponent } from '../../components/poster/poster.component';
import { ProgressTrackComponent } from '../../components/progress-track/progress-track.component';
import { PictureTask } from '../../models/cast.model';
import { EntryRequest, FieldErrors } from '../../models/entry.model';
import { Task, TaskQuery } from '../../models/task.model';
import { FieldService } from '../../services/field.service';
import { PersonService } from '../../services/person.service';
import { TaskService } from '../../services/task.service';
import { failureMessage, readableErrors } from '../../utils/api-error';
import { hideConflictLine, hideConflictOf } from '../../utils/entry-hide';
import { errorsOf, fieldValuesOf } from '../../utils/field-values';

/** Actor picture tasks per page (step 25). */
export const ACTOR_PAGE_SIZE = 10;
/** How long the message after an actor answer (with Undo) stays, in ms (the Actors page's 15 s). */
export const ACTOR_MESSAGE_MS = 15000;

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
 *
 * Below the inbox, the actor picture tasks (step 25, plan.md → Feature 16; `components/actor-picture-tasks`): one row
 * per actor without a picture, answered by Assign a picture (the Actors page's picture dialog, reused) or Leave empty
 * (the unknown mark, with Undo); the answered actor leaves the list. The summary line counts both kinds.
 */
@Component({
  selector: 'app-tasks-page',
  imports: [
    RouterLink,
    MatButtonModule,
    MatIconModule,
    MatPaginatorModule,
    MatTooltipModule,
    ActorPictureTasksComponent,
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
  private readonly people = inject(PersonService);
  private readonly dialog = inject(MatDialog);
  private readonly snackBar = inject(MatSnackBar);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);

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

  /** The actor picture tasks (step 25). */
  readonly actorTasks = signal<PictureTask[]>([]);
  readonly actorTotal = signal(0);
  readonly actorPage = signal(0);
  readonly actorSize = signal(ACTOR_PAGE_SIZE);
  readonly actorsLoaded = signal(false);
  /** The actor whose answer is being saved. */
  readonly actorBusy = signal<string | null>(null);
  /** After an answer: the row position whose next actor gets the focus once the list has loaded again. */
  private focusActorAt: number | null = null;
  /** The summary line: "3 entries need input · 4 actors need a picture" (only the kinds with tasks). */
  protected readonly summary = computed(() => {
    const parts: string[] = [];
    if (this.total()) parts.push(this.total() === 1 ? '1 entry needs input' : `${this.total()} entries need input`);
    if (this.actorTotal()) {
      parts.push(this.actorTotal() === 1 ? '1 actor needs a picture' : `${this.actorTotal()} actors need a picture`);
    }
    return parts.join(' · ');
  });

  /** Inbox and quick-fill loads; `switchMap` drops an older request, so the last one always wins. */
  private readonly inboxRequests = new Subject<TaskQuery>();
  private readonly fillRequests = new Subject<{ position: number; handled: number }>();
  private readonly actorRequests = new Subject<{ page: number; size: number }>();

  constructor() {
    this.actorRequests
      .pipe(
        switchMap(({ page, size }) =>
          this.people.pictureTasks(page, size).pipe(
            catchError((err: unknown) => {
              this.actorsLoaded.set(true);
              this.error.set(failureMessage(err, 'Could not load the actors without a picture.'));
              return EMPTY;
            }),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((result) => {
        // the last row of the last page was answered: show the page before it
        if (result.items.length === 0 && result.total > 0 && this.actorPage() > 0) {
          this.actorPage.set(Math.max(0, Math.ceil(result.total / this.actorSize()) - 1));
          this.loadActors();
          return;
        }
        this.actorTasks.set(result.items);
        this.actorTotal.set(result.total);
        this.actorsLoaded.set(true);
        this.focusAfterActorLoad();
      });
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
    this.loadActors();
  }

  // ---------------------------------------------------------------------------------------------------------------
  // Actor picture tasks (step 25)
  // ---------------------------------------------------------------------------------------------------------------

  loadActors(): void {
    this.actorRequests.next({ page: this.actorPage(), size: this.actorSize() });
  }

  onActorPage(event: PageEvent): void {
    this.actorPage.set(event.pageIndex);
    this.actorSize.set(event.pageSize);
    this.loadActors();
  }

  /** Assign a picture: the Actors page's picture dialog; a saved picture takes the actor off the list. */
  assignPicture(task: PictureTask): void {
    const position = this.positionOf(task);
    const ref = this.dialog.open<PictureDialogComponent, PictureDialogData>(PictureDialogComponent, {
      data: { person: task.person },
      width: '560px',
      maxWidth: 'calc(100vw - 32px)',
      ariaLabel: pictureDialogHeading(task.person),
      autoFocus: 'first-tabbable',
      restoreFocus: false,
    });
    let saved = false;
    ref.componentInstance.chosen.subscribe((url) => {
      ref.componentRef?.setInput('busy', true);
      ref.componentRef?.setInput('error', null);
      this.people.setPicture(task.person.id, url).subscribe({
        next: () => {
          saved = true;
          ref.close();
          this.snackBar.open(`Picture of ${task.person.name} saved.`, undefined, {
            duration: ACTOR_MESSAGE_MS,
            politeness: 'polite',
          });
          this.focusActorAt = position;
          this.loadActors();
        },
        error: (err: unknown) => {
          ref.componentRef?.setInput('busy', false);
          ref.componentRef?.setInput('error', readableErrors(errorsOf(err), () => 'Picture URL').join(' '));
        },
      });
    });
    ref.afterClosed().subscribe(() => {
      if (!saved) this.focusActorButton(task.person.id, '.assign');
    });
  }

  /** Leave empty: the unknown mark; the actor leaves the list, the message offers Undo (clears the mark again). */
  leavePictureEmpty(task: PictureTask): void {
    const position = this.positionOf(task);
    this.actorBusy.set(task.person.id);
    this.people.markPictureUnknown(task.person.id).subscribe({
      next: () => {
        this.actorBusy.set(null);
        this.snackBar
          .open(`Picture of ${task.person.name} left empty.`, 'Undo', {
            duration: ACTOR_MESSAGE_MS,
            politeness: 'polite',
          })
          .onAction()
          .subscribe(() => this.undoLeaveEmpty(task));
        this.focusActorAt = position;
        this.loadActors();
      },
      error: (err: unknown) => {
        this.actorBusy.set(null);
        this.error.set(failureMessage(err, `The picture of ${task.person.name} could not be left empty.`));
      },
    });
  }

  private undoLeaveEmpty(task: PictureTask): void {
    this.people.clearPictureUnknown(task.person.id).subscribe({
      next: () => this.loadActors(),
      error: (err: unknown) => this.error.set(failureMessage(err, 'The change could not be undone.')),
    });
  }

  private positionOf(task: PictureTask): number {
    return Math.max(0, this.actorTasks().findIndex((t) => t.person.id === task.person.id));
  }

  /** After an answer: the row now at the answered one's place (or the last one), else the page heading. */
  private focusAfterActorLoad(): void {
    const position = this.focusActorAt;
    if (position === null) return;
    this.focusActorAt = null;
    afterNextRender(
      () => {
        const rows = this.host.nativeElement.querySelectorAll<HTMLElement>('.actor-row');
        const row = rows[Math.min(position, rows.length - 1)];
        const target = row?.querySelector<HTMLElement>('.assign') ?? this.host.nativeElement.querySelector('h2');
        target?.focus();
      },
      { injector: this.injector },
    );
  }

  private focusActorButton(personId: string, selector: string): void {
    const row = this.host.nativeElement.querySelector(`.actor-row[data-id="${CSS.escape(personId)}"]`);
    row?.querySelector<HTMLElement>(selector)?.focus();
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
        // refused because the entry is in collections it must not be in (full build): a task answer has no way to send
        // the change again over them, so the line only says so and the answer stays in the form
        const conflict = hideConflictOf(err);
        this.errors.set(conflict ? { request: hideConflictLine(task.entry.title, conflict) } : errorsOf(err));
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
