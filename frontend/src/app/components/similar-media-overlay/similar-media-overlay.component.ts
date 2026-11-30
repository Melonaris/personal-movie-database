import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogConfig, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { Observable } from 'rxjs';
import { EntryType } from '../../models/field.model';
import { SimilarMedia, TmdbValues } from '../../models/tmdb.model';
import { formatDuration, typeYearText } from '../../utils/field-format';
import { seasonsSummary, tmdbErrorOf } from '../../utils/tmdb-values';
import { PosterComponent } from '../poster/poster.component';

/**
 * What the overlay shows: the card's title as the list has it and, since components call no service, the opener's
 * request for the rest (`TmdbService.preview` of the title), subscribed when the overlay opens.
 */
export interface SimilarMediaOverlayData {
  item: SimilarMedia;
  details: Observable<TmdbValues>;
}

/** What the overlay closes with: open the library entry, add the title, or nothing (closed). */
export type SimilarMediaOverlayResult = 'open' | 'add' | undefined;

/** The heading's id, which names the dialog. */
export const SIMILAR_OVERLAY_TITLE = 'similar-overlay-title';

/** The config an opener passes to `MatDialog.open`: 640 px, full screen at phone width (styles.scss `.similar-overlay`). */
export function similarMediaOverlayConfig(data: SimilarMediaOverlayData): MatDialogConfig<SimilarMediaOverlayData> {
  return {
    data,
    panelClass: 'similar-overlay',
    width: '640px',
    maxWidth: '95vw',
    ariaLabelledBy: SIMILAR_OVERLAY_TITLE,
    restoreFocus: true,
  };
}

/** The title's page on TMDB's site. */
export function tmdbPageUrl(type: EntryType, tmdbId: number): string {
  return `https://www.themoviedb.org/${type === 'MOVIE' ? 'movie' : 'tv'}/${tmdbId}`;
}

/**
 * One title of the Similar tab (step 33, plan.md → Feature 24 "The overlay"), the content of a Material dialog. It
 * shows at once what the list has (poster, title, type and year) and fills in the runtime or the seasons, the genres
 * (plain chips, no links) and the overview from the preview the opener passed; "Loading details…" while that loads,
 * an error line when it fails (the buttons keep working). Open on TMDB is a link to TMDB's page in a new tab; Open in
 * library (the title has a library entry) or Add to library close the overlay with `'open'` / `'add'`, and the opener
 * acts on it. Escape, the close button and the backdrop close it with nothing; the focus returns to the card.
 */
@Component({
  selector: 'app-similar-media-overlay',
  imports: [MatButtonModule, MatDialogModule, MatIconModule, PosterComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './similar-media-overlay.component.html',
  styleUrl: './similar-media-overlay.component.scss',
})
export class SimilarMediaOverlayComponent {
  private readonly data = inject<SimilarMediaOverlayData>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<SimilarMediaOverlayComponent, SimilarMediaOverlayResult>>(MatDialogRef);

  protected readonly item = this.data.item;
  protected readonly titleId = SIMILAR_OVERLAY_TITLE;
  protected readonly meta = typeYearText(this.item.type, this.item.year);
  protected readonly tmdbUrl = tmdbPageUrl(this.item.type, this.item.tmdbId);
  protected readonly inLibrary = !!this.item.entryId;

  protected readonly details = signal<TmdbValues | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal<string | null>(null);

  /** "2 h 49 min" for a movie, "5 seasons · 62 episodes" for a series; null when TMDB has neither. */
  protected readonly length = computed(() => {
    const d = this.details();
    if (!d) return null;
    if (this.item.type === 'MOVIE') return d.runtimeMinutes ? formatDuration(d.runtimeMinutes) : null;
    return d.seasons?.length ? seasonsSummary(d.seasons) : null;
  });
  /** "Movie · 2013 · 2 h 49 min": what the list has, then the length once the details are in. */
  protected readonly metaLine = computed(() => [this.meta, this.length()].filter(Boolean).join(' · '));
  protected readonly genres = computed(() => (this.details()?.genres ?? []).map((g) => g.name));
  protected readonly overview = computed(() => this.details()?.description?.trim() || null);

  constructor() {
    this.data.details.pipe(takeUntilDestroyed(inject(DestroyRef))).subscribe({
      next: (values) => {
        this.details.set(values);
        this.loading.set(false);
      },
      error: (err: unknown) => {
        this.error.set(tmdbErrorOf(err));
        this.loading.set(false);
      },
    });
  }

  /** Open in library / Add to library: the overlay closes and the opener goes on. */
  protected close(result: 'open' | 'add'): void {
    this.ref.close(result);
  }
}
