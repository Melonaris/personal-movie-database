import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { ActivatedRoute, Router } from '@angular/router';
import { TmdbDiffComponent } from '../../components/tmdb-diff/tmdb-diff.component';
import { Entry, EntryRequest } from '../../models/entry.model';
import { TmdbDiff } from '../../models/tmdb.model';
import { EntryService } from '../../services/entry.service';
import { FieldService } from '../../services/field.service';
import { TmdbService } from '../../services/tmdb.service';
import { TrailerService } from '../../services/trailer.service';
import { readableErrors } from '../../utils/api-error';
import { errorsOf } from '../../utils/field-values';
import { TMDB_ATTRIBUTION, tmdbErrorOf } from '../../utils/tmdb-values';

/**
 * "Refresh from TMDB" for one entry: loads the entry and its comparison with TMDB, and saves the values the user
 * ticks through the normal entry update. Your own edits are never overwritten without asking.
 */
@Component({
  selector: 'app-refresh-page',
  imports: [MatProgressBarModule, TmdbDiffComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './refresh.page.html',
  styleUrl: './refresh.page.scss',
})
export class RefreshPage implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly entries = inject(EntryService);
  private readonly tmdb = inject(TmdbService);
  private readonly fieldService = inject(FieldService);
  private readonly trailers = inject(TrailerService);

  protected readonly attribution = TMDB_ATTRIBUTION;
  protected readonly fields = this.fieldService.fields;
  readonly entry = signal<Entry | null>(null);
  readonly diff = signal<TmdbDiff | null>(null);
  readonly notFound = signal(false);
  readonly error = signal<string | null>(null);
  readonly busy = signal(false);
  private id = '';

  ngOnInit(): void {
    this.fieldService.load().subscribe({ error: () => undefined });
    this.id = this.route.snapshot.paramMap.get('id') ?? '';
    this.entries.get(this.id).subscribe({
      next: (e) => {
        this.entry.set(e);
        this.tmdb.diff(this.id).subscribe({
          next: (d) => this.diff.set(d),
          error: (err: unknown) => this.error.set(tmdbErrorOf(err)),
        });
      },
      error: () => this.notFound.set(true),
    });
  }

  take(request: EntryRequest): void {
    this.busy.set(true);
    this.error.set(null);
    this.entries.update(this.id, request).subscribe({
      next: () => void this.router.navigate(['/entries', this.id]),
      error: (err: unknown) => {
        this.busy.set(false);
        this.error.set(readableErrors(errorsOf(err)).join(' '));
      },
    });
  }

  /** Plays a trailer key in the overlay (step 16): TMDB's or the entry's. */
  playTrailer(key: string): void {
    this.trailers.open(key, this.entry()?.title);
  }

  back(): void {
    void this.router.navigate(['/entries', this.id]);
  }
}
