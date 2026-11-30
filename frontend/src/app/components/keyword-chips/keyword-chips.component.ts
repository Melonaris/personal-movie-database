import { ChangeDetectionStrategy, Component, computed, input, linkedSignal, output } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { TmdbKeyword } from '../../models/tmdb.model';
import { KEYWORDS_SHOWN, isKeywordTicked } from '../../utils/keyword-ticks';

/** One click on a keyword chip: the keyword and whether it is ticked now. */
export interface KeywordToggle {
  keyword: TmdbKeyword;
  ticked: boolean;
}

/**
 * TMDB's keywords as chips to keep or click away (step 34, plan.md → Feature 25), on the Check step and the comparison
 * screen. Each chip is a toggle button (`aria-pressed`): ticked with a check mark, unticked dimmed with a plus; a click
 * emits `toggled`, the page keeps the ticks (`utils/keyword-ticks`). The first {@link KEYWORDS_SHOWN} show; the rest
 * wait behind "Show N more" (they start unticked, the page's ticks decide). A new list hides the rest again. Inputs
 * and outputs only.
 */
@Component({
  selector: 'app-keyword-chips',
  imports: [MatIconModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './keyword-chips.component.html',
  styleUrl: './keyword-chips.component.scss',
})
export class KeywordChipsComponent {
  /** TMDB's keywords, in TMDB's order. */
  readonly keywords = input<readonly TmdbKeyword[]>([]);
  /** The ticked TMDB keyword ids. */
  readonly ticked = input<readonly number[]>([]);
  /** The list's accessible name. */
  readonly label = input('Keywords from TMDB');

  readonly toggled = output<KeywordToggle>();

  /** All keywords show (after "Show more"); a new list starts with only the first ones again. */
  protected readonly expanded = linkedSignal({ source: this.keywords, computation: () => false });

  protected readonly shown = computed(() =>
    this.expanded() ? this.keywords() : this.keywords().slice(0, KEYWORDS_SHOWN),
  );

  /** How many wait behind "Show more" (0 when all show). */
  protected readonly more = computed(() => (this.expanded() ? 0 : Math.max(0, this.keywords().length - KEYWORDS_SHOWN)));

  protected isTicked(keyword: TmdbKeyword): boolean {
    return isKeywordTicked(keyword, this.ticked());
  }

  protected toggle(keyword: TmdbKeyword): void {
    this.toggled.emit({ keyword, ticked: !this.isTicked(keyword) });
  }

  protected showMore(): void {
    this.expanded.set(true);
  }
}
