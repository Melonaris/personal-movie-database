import { ChangeDetectionStrategy, Component, input, output, signal } from '@angular/core';
import { MatTooltipModule } from '@angular/material/tooltip';
import { TmdbSearchResult } from '../../models/tmdb.model';
import { ClippedTextComponent } from '../clipped-text/clipped-text.component';
import { PosterComponent } from '../poster/poster.component';

/**
 * TMDB search results to pick from, as a grid of poster cards (plan.md → Feature 9 "Add dialog"): poster (or the
 * placeholder), title on one line (the full title in a tooltip only when it is cut, also on keyboard focus) and year.
 * Each card is a button ("Pick <title>, <year>"); the picked one (`pickedId`, while its data loads) is
 * `aria-pressed` with the amber outline. Inputs and outputs only.
 */
@Component({
  selector: 'app-tmdb-results',
  imports: [MatTooltipModule, ClippedTextComponent, PosterComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './tmdb-results.component.html',
  styleUrl: './tmdb-results.component.scss',
})
export class TmdbResultsComponent {
  readonly results = input<TmdbSearchResult[]>([]);
  /** The result whose data is loading (outlined, `aria-pressed`); null when none. */
  readonly pickedId = input<number | null>(null);
  readonly picked = output<TmdbSearchResult>();

  /** The TMDB ids whose title is cut. */
  protected readonly cut = signal<ReadonlySet<number>>(new Set());

  protected label(r: TmdbSearchResult): string {
    return r.year ? `Pick ${r.title}, ${r.year}` : `Pick ${r.title}`;
  }

  protected setCut(id: number, cut: boolean): void {
    this.cut.update((ids) => {
      const next = new Set(ids);
      if (cut) {
        next.add(id);
      } else {
        next.delete(id);
      }
      return next;
    });
  }
}
