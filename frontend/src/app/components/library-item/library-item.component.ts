import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink } from '@angular/router';
import { Entry } from '../../models/entry.model';
import { Watchthrough } from '../../models/watch.model';
import { episodeFraction, episodeText } from '../../utils/watch-format';
import { ClippedTextComponent } from '../clipped-text/clipped-text.component';
import { ItemBadgeComponent } from '../item-badge/item-badge.component';
import { PosterComponent } from '../poster/poster.component';
import { ProgressTrackComponent } from '../progress-track/progress-track.component';
import { PillStatus, StatusPillComponent } from '../status-pill/status-pill.component';

/** A library entry as a row of the list or as a card of the grid. */
export type LibraryItemView = 'row' | 'card';

/** The watch progress the item shows (from `GET /api/continue-watching`). */
export type ItemProgress = Pick<
  Watchthrough,
  'currentSeason' | 'currentEpisode' | 'seasonEpisodes' | 'episodesWatched' | 'totalEpisodes'
>;

let nextId = 0;

/**
 * One entry of the library (plan.md → Feature 9 "Library page"), a link to its page: poster, title (one line, the full
 * title in a tooltip only when it is cut, also on keyboard focus), the item badge after it, the rating, type and year,
 * the status pill (Watchlist and Watching; none for Watched) and, for a series being watched, the episode and the
 * progress bar. The link's accessible name is the title; the rest is its description. Inputs only.
 */
@Component({
  selector: 'app-library-item',
  imports: [
    RouterLink,
    MatIconModule,
    MatTooltipModule,
    ClippedTextComponent,
    ItemBadgeComponent,
    PosterComponent,
    ProgressTrackComponent,
    StatusPillComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './library-item.component.html',
  styleUrl: './library-item.component.scss',
  host: { '[attr.data-view]': 'view()' },
})
export class LibraryItemComponent {
  readonly entry = input.required<Entry>();
  readonly view = input<LibraryItemView>('row');
  /** The progress of the running watchthrough of a series being watched, when the list has it. */
  readonly progress = input<ItemProgress | null | undefined>(null);

  /** Whether the title is cut (then the link carries the tooltip). */
  protected readonly cut = signal(false);

  private readonly id = `library-item-${nextId++}`;
  protected readonly ids = {
    name: `${this.id}-name`,
    meta: `${this.id}-meta`,
    episode: `${this.id}-episode`,
    pill: `${this.id}-pill`,
    rating: `${this.id}-rating`,
  };

  protected readonly watching = computed(() => this.entry().watchthroughStatus === 'IN_PROGRESS');
  /** Watching for a series being watched, Watchlist for an entry on the watchlist; none for Watched (or no status). */
  protected readonly pill = computed<PillStatus | null>(() => {
    if (this.watching()) return 'watching';
    return this.entry().status === 'WANT_TO_WATCH' ? 'watchlist' : null;
  });
  protected readonly rating = computed(() => this.entry().rating ?? null);
  /** "Series · 2022". */
  protected readonly typeYear = computed(() => {
    const e = this.entry();
    const type = e.type === 'MOVIE' ? 'Movie' : 'Series';
    return e.releaseDate ? `${type} · ${e.releaseDate.slice(0, 4)}` : type;
  });
  private readonly running = computed(() => (this.watching() ? (this.progress() ?? null) : null));
  /** "S2E5 of 10" for a series being watched (nothing before the first progress update). */
  protected readonly episode = computed(() => {
    const p = this.running();
    return p ? episodeText(p) : null;
  });
  /** A row's second line: "Series · 2022 · S2E5 of 10". */
  protected readonly rowMeta = computed(() => {
    const ep = this.episode();
    return ep ? `${this.typeYear()} · ${ep}` : this.typeYear();
  });
  /** Episodes watched of all episodes, for a series being watched with season data. */
  protected readonly fraction = computed(() => {
    const p = this.running();
    return p ? episodeFraction(p) : null;
  });

  /** What is read after the title: type and year (and in a row the episode), the episode of a card, pill, rating. */
  protected readonly describedBy = computed(() => {
    const ids = [this.ids.meta];
    if (this.view() === 'card' && this.episode()) ids.push(this.ids.episode);
    if (this.pill()) ids.push(this.ids.pill);
    if (this.rating() !== null) ids.push(this.ids.rating);
    return ids.join(' ');
  });
}
