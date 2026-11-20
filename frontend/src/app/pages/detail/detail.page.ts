import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatChipsModule } from '@angular/material/chips';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { EntryFormComponent, LabelSearch } from '../../components/entry-form/entry-form.component';
import { EntryOptionsComponent } from '../../components/entry-options/entry-options.component';
import { ItemBadgeComponent } from '../../components/item-badge/item-badge.component';
import { WatchLogComponent } from '../../components/watch-log/watch-log.component';
import { ProgressUpdate, WatchthroughPanelComponent } from '../../components/watchthrough-panel/watchthrough-panel.component';
import { Entry, EntryRequest, FieldErrors } from '../../models/entry.model';
import { Label } from '../../models/label.model';
import { EntryService } from '../../services/entry.service';
import { FieldService } from '../../services/field.service';
import { LabelService } from '../../services/label.service';
import { WatchService } from '../../services/watch.service';
import { StartWatchthroughRequest, WatchEvent, WatchEventRequest, Watchthrough } from '../../models/watch.model';
import { Season } from '../../models/tmdb.model';
import { readableErrors } from '../../utils/api-error';
import { isEntryOption } from '../../utils/entry-options';
import { formatFieldValue } from '../../utils/field-format';
import { errorsOf, fieldValueOf, fieldValuesOf } from '../../utils/field-values';
import { labelSuggestions } from '../../utils/label-suggestions';

/**
 * One entry: all its fields (formatted per type, "needs input" for open tasks), tags and genres, an edit form generated
 * from /api/fields, the entry options (saved as soon as they change), and "move to trash". Entries with a TMDB id link
 * to the comparison screen ("Refresh from TMDB"). Movies show their watch log, series their watchthrough panel; both
 * change the entry too (status, last watched), so it is reloaded after every watch change.
 */
@Component({
  selector: 'app-detail-page',
  imports: [
    MatButtonModule,
    MatChipsModule,
    RouterLink,
    EntryFormComponent,
    EntryOptionsComponent,
    ItemBadgeComponent,
    WatchLogComponent,
    WatchthroughPanelComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './detail.page.html',
  styleUrl: './detail.page.scss',
})
export class DetailPage implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly entries = inject(EntryService);
  private readonly fieldService = inject(FieldService);
  private readonly labelService = inject(LabelService);
  private readonly watchService = inject(WatchService);

  readonly entry = signal<Entry | null>(null);
  readonly notFound = signal(false);
  readonly editing = signal(false);
  readonly busy = signal(false);
  readonly errors = signal<FieldErrors>({});
  /** The page's own errors (outside the form) as lines, the fields named by their labels. */
  protected readonly errorLines = computed(() =>
    readableErrors(this.errors(), (key) => this.fieldService.field(key)?.label),
  );
  private readonly labels = labelSuggestions(this.labelService.search.bind(this.labelService));
  readonly tagSuggestions = this.labels.tags;
  readonly genreSuggestions = this.labels.genres;
  readonly watchEvents = signal<WatchEvent[]>([]);
  readonly watchthroughs = signal<Watchthrough[]>([]);
  readonly seasons = signal<Season[]>([]);
  readonly watchErrors = signal<FieldErrors>({});
  readonly watchBusy = signal(false);
  protected readonly fields = this.fieldService.fields;
  /** The entry's fields as form values. */
  protected readonly initial = computed(() => {
    const e = this.entry();
    return e ? fieldValuesOf(e) : {};
  });

  protected readonly rows = computed(() => {
    const e = this.entry();
    if (!e) {
      return [];
    }
    return this.fieldService
      .fieldsFor(e.type)
      .filter((f) => f.widget !== 'chips' && !isEntryOption(f) && f.key !== 'title' && e.fieldStates[f.key])
      .map((f) => {
        const value = fieldValueOf(e, f.key)!;
        return {
          key: f.key,
          label: f.label,
          text: formatFieldValue(f, value) || '–',
          needsInput: value.state === 'MISSING' && f.needsInput,
        };
      });
  });

  protected readonly labelGroups = computed<{ title: string; labels: Label[] }[]>(() => {
    const e = this.entry();
    return e
      ? [
          { title: 'Genres', labels: e.genres },
          { title: 'Tags', labels: e.tags },
        ]
      : [];
  });

  ngOnInit(): void {
    this.fieldService.load().subscribe({ error: () => undefined });
    const id = this.route.snapshot.paramMap.get('id') ?? '';
    this.entries.get(id).subscribe({
      next: (e) => {
        this.entry.set(e);
        this.loadWatchData(e);
      },
      error: () => this.notFound.set(true),
    });
  }

  private loadWatchData(e: Entry): void {
    if (e.type === 'MOVIE') {
      this.watchService.events(e.id).subscribe({ next: (list) => this.watchEvents.set(list), error: () => undefined });
    } else {
      this.watchService.watchthroughs(e.id).subscribe({
        next: (w) => {
          this.watchthroughs.set(w.items);
          this.seasons.set(w.seasons);
        },
        error: () => undefined,
      });
    }
  }

  /** Runs one watch change, then reloads the entry and the watch data (the status and last watched may have changed). */
  private change(call: Observable<unknown>): void {
    const e = this.entry();
    if (!e) {
      return;
    }
    this.watchBusy.set(true);
    call.subscribe({
      next: () => {
        this.watchErrors.set({});
        this.watchBusy.set(false);
        this.entries.get(e.id).subscribe({
          next: (fresh) => this.entry.set(fresh),
          error: (err: unknown) => this.watchErrors.set(errorsOf(err)),
        });
        this.loadWatchData(e);
      },
      error: (err: unknown) => {
        this.watchBusy.set(false);
        this.watchErrors.set(errorsOf(err));
      },
    });
  }

  logViewing(request: WatchEventRequest): void {
    this.withEntry((id) => this.change(this.watchService.logEvent(id, request)));
  }

  removeViewing(eventId: string): void {
    this.withEntry((id) => this.change(this.watchService.deleteEvent(id, eventId)));
  }

  startWatching(request: StartWatchthroughRequest): void {
    this.withEntry((id) => this.change(this.watchService.start(id, request)));
  }

  setProgress(update: ProgressUpdate): void {
    this.withEntry((id) => this.change(this.watchService.setProgress(id, update.id, update.progress)));
  }

  finishWatchthrough(wid: string): void {
    this.withEntry((id) => this.change(this.watchService.finish(id, wid)));
  }

  abandonWatchthrough(wid: string): void {
    this.withEntry((id) => this.change(this.watchService.abandon(id, wid)));
  }

  removeWatchthrough(wid: string): void {
    this.withEntry((id) => this.change(this.watchService.deleteWatchthrough(id, wid)));
  }

  private withEntry(run: (id: string) => void): void {
    const e = this.entry();
    if (e) {
      run(e.id);
    }
  }

  save(request: EntryRequest): void {
    const e = this.entry();
    if (!e) {
      return;
    }
    this.busy.set(true);
    this.entries.update(e.id, request).subscribe({
      next: (updated) => {
        this.entry.set(updated);
        this.errors.set({});
        this.editing.set(false);
        this.busy.set(false);
      },
      error: (err: unknown) => {
        this.busy.set(false);
        this.errors.set(errorsOf(err));
      },
    });
  }

  /**
   * Saves a changed entry option. The entry shows the new value right away; if saving fails it is set back, so the
   * option springs back to what is actually saved.
   */
  saveOptions(change: EntryRequest): void {
    const e = this.entry();
    if (e) {
      // the options are properties of the entry under the same names
      this.entry.set(Object.assign({}, e, change));
      this.entries.update(e.id, change).subscribe({
        next: (updated) => {
          this.entry.set(updated);
          this.errors.set({});
        },
        error: (err: unknown) => {
          this.entry.set(e);
          this.errors.set(errorsOf(err));
        },
      });
    }
  }

  searchLabels(search: LabelSearch): void {
    this.labels.search(search.kind, search.query);
  }

  moveToTrash(): void {
    const e = this.entry();
    if (e) {
      this.entries.delete(e.id).subscribe({
        next: () => void this.router.navigateByUrl('/'),
        error: (err: unknown) => this.errors.set(errorsOf(err)),
      });
    }
  }
}
