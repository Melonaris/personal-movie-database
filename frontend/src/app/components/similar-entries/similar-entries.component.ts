import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { SimilarEntry } from '../../models/tmdb.model';
import { typeYearText } from '../../utils/field-format';
import { PILL_TEXT, PillStatus } from '../status-pill/status-pill.component';
import { ItemBadgeComponent } from '../item-badge/item-badge.component';
import { PosterComponent } from '../poster/poster.component';

/**
 * A duplicate note of the add flow (no role of its own: the page renders it into a permanent `role="status"`
 * region, review R85): each possible duplicate with its small poster, title, type and
 * year, and "Open it" to the existing entry. A warning, never a block: on the Title step the page's own button reads
 * "This is a new entry". `strong` is the TMDB-id warning at the top of the Check step (step 18.9: an entry with the
 * same TMDB id exists): "You already have this TMDB title: <title> (<year>, <status>)" and its own "This is a new
 * entry" (`proceed`), which dismisses it. In the add wizard's collection mode (step 28.10) each match can also get an
 * action (`actionLabel`, e.g. "Add it to Phase 1": `added`), except those already in (`alreadyIn`, which show
 * `alreadyText` instead) and those the collection can't hold (not in `offered`). Inputs and outputs only.
 */
@Component({
  selector: 'app-similar-entries',
  imports: [RouterLink, MatButtonModule, ItemBadgeComponent, PosterComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './similar-entries.component.html',
  styleUrl: './similar-entries.component.scss',
})
export class SimilarEntriesComponent {
  readonly matches = input<SimilarEntry[]>([]);
  readonly strong = input(false);
  /** The strong warning's "This is a new entry": dismiss it and go on. */
  readonly proceed = output<void>();
  /** The action each match gets (collection mode: "Add it to Phase 1"); none without. */
  readonly actionLabel = input<string | null>(null);
  /** Matches that are already in (no action, `alreadyText` instead). */
  readonly alreadyIn = input<readonly string[]>([]);
  readonly alreadyText = input('');
  /** The matches the action is offered for; null = every one. */
  readonly offered = input<readonly string[] | null>(null);
  /** The action was picked for a match. */
  readonly added = output<SimilarEntry>();

  protected isIn(m: SimilarEntry): boolean {
    return this.alreadyIn().includes(m.id);
  }

  protected canAdd(m: SimilarEntry): boolean {
    const offered = this.offered();
    return this.actionLabel() !== null && !this.isIn(m) && (offered === null || offered.includes(m.id));
  }

  protected describe(m: SimilarEntry): string {
    return typeYearText(m.type, m.year);
  }

  /** "1995, Watched": the year and the status as the library names it (Watching for a running watchthrough). */
  protected strongDetails(m: SimilarEntry): string {
    const pill: PillStatus | undefined = m.watching
      ? 'watching'
      : m.status === 'WANT_TO_WATCH'
        ? 'watchlist'
        : m.status === 'WATCHED'
          ? 'watched'
          : undefined;
    const status = pill && PILL_TEXT[pill];
    return [m.year, status].filter((part) => part !== undefined).join(', ') || this.describe(m);
  }
}
