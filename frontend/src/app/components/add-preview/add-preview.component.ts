import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { EntryCard, EntryCardComponent } from '../entry-card/entry-card.component';
import { UNKNOWN_TEXT } from '../value-or-unknown/value-or-unknown.component';

/** One line of the summary list; `trailer` is drawn as the "Watch trailer" button. */
interface SummaryLine {
  key: string;
  label: string;
  text: string;
}

/**
 * The add flow's Preview step (step 18.10, plan.md → Feature 9 "Add dialog" 4): nothing to edit. The larger
 * `app-entry-card` and a summary list of what will be saved: title, release date in full, runtime (seasons for a
 * series), trailer ("Watch trailer" opens the overlay, else "Unknown"), cast (the number of picked roles,
 * "None" without), studios and (series) networks (step 21, the names, "None" without), and with Watched the Last watched
 * date, and (step 28.11) the collections it goes into ("None" without; no line in the add dialog's collection mode);
 * any other empty value reads
 * "Unknown". A failed create's errors show as lines. "Create" (primary)
 * and "Back". Inputs and outputs only: the page creates and plays the trailer.
 */
@Component({
  selector: 'app-add-preview',
  imports: [MatButtonModule, MatIconModule, EntryCardComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './add-preview.component.html',
  styleUrl: './add-preview.component.scss',
})
export class AddPreviewComponent {
  readonly card = input.required<EntryCard>();
  /** A failed create's errors, one line each. */
  readonly errors = input<string[]>([]);
  readonly busy = input(false);
  /** The primary button's label: Add where the entry only joins the dialog's list (the runs, step 28.17). */
  readonly createLabel = input('Create');
  /** The names of the collections the entry goes into (step 28.11); null for no line (collection mode). */
  readonly collections = input<string[] | null>(null);
  /** How many shorts are added with the entry; no line without any. */
  readonly shorts = input(0);

  readonly created = output<void>();
  readonly back = output<void>();
  /** The trailer key to play; the page opens the overlay. */
  readonly trailerPreview = output<string>();

  protected readonly unknown = UNKNOWN_TEXT;

  protected readonly lines = computed<SummaryLine[]>(() => {
    const c = this.card();
    const or = (text: string | undefined): string => (text ? text : UNKNOWN_TEXT);
    const cast = c.castCount === 0 ? 'None' : c.castCount === 1 ? '1 role' : `${c.castCount} roles`;
    const list = (names: string[] | undefined): string => (names?.length ? names.join(', ') : 'None');
    return [
      { key: 'title', label: 'Title', text: or(c.title) },
      { key: 'releaseDate', label: 'Release date', text: or(c.releaseDate) },
      c.type === 'SERIES'
        ? { key: 'seasons', label: 'Seasons', text: or(c.seasons) }
        : { key: 'runtime', label: 'Runtime', text: or(c.runtime) },
      { key: 'trailer', label: 'Trailer', text: or(c.trailer) },
      // step 21: the studios, and a series' networks ("None" without, like the cast)
      { key: 'studio', label: 'Studio', text: list(c.studios) },
      ...(c.type === 'SERIES' ? [{ key: 'network', label: 'Network', text: list(c.networks) }] : []),
      { key: 'cast', label: 'Cast', text: cast },
      ...(this.shorts() > 0 ? [{ key: 'shorts', label: 'Shorts', text: this.shorts() === 1 ? '1 short' : `${this.shorts()} shorts` }] : []),
      // Watched: the day the new entry's one viewing is logged on
      ...(c.lastWatched ? [{ key: 'lastWatched', label: 'Last watched', text: c.lastWatched }] : []),
      // step 28.11: the collections row of the Check step
      ...(this.collections() !== null ? [{ key: 'collections', label: 'Collections', text: list(this.collections() ?? []) }] : []),
    ];
  });
}
