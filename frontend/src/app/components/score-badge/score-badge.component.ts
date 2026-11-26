import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { MatTooltip, MatTooltipModule } from '@angular/material/tooltip';
import { ScoredEntry, scoreDetails, scoreText } from '../../utils/score-format';

/** Where the badge sits: a library row, on a library card's poster, or the entry page's title row. */
export type ScoreBadgeVariant = 'row' | 'card' | 'page';

/**
 * An entry's ranking score (step 23.8, plan.md → Feature 14 "Display", ranking-spec 16.1): the score with one decimal,
 * "Unranked" for an eligible entry without rounds, nothing for an entry without watch history. Hovering the score, or
 * tapping it, shows "Score 7.4", "Certainty 78 % (fairly settled)" and "Likely between 6.9 and 7.8" (a Material
 * tooltip, so it is never clipped by a card); "Unranked" has no certainty and so no popover.
 *
 * Inside a link (`inLink`, a library row or card) the score is a plain span: a mouse click on it opens the entry like
 * the rest of the row, a tap shows the popover instead; the link's description reads the details. Elsewhere it is a
 * button: hover and keyboard focus show the popover, a tap or Enter toggles it. Inputs only.
 */
@Component({
  selector: 'app-score-badge',
  imports: [MatTooltipModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './score-badge.component.html',
  styleUrl: './score-badge.component.scss',
  host: { '[attr.data-variant]': 'variant()' },
})
export class ScoreBadgeComponent {
  readonly entry = input.required<ScoredEntry>();
  /** The badge is inside a link: no button of its own. */
  readonly inLink = input(false);
  readonly variant = input<ScoreBadgeVariant>('row');

  /** The score with one decimal, or null when the entry has none. */
  protected readonly score = computed(() => {
    const s = this.entry().score;
    return s === undefined || s === null ? null : scoreText(s);
  });
  protected readonly unranked = computed(() => this.score() === null && this.entry().unranked === true);
  private readonly details = computed(() => scoreDetails(this.entry()));
  /** The popover's lines. */
  protected readonly popover = computed(() => this.details().join('\n'));
  /** What a screen reader hears: "Score 7.4, certainty 78 % (fairly settled), likely between 6.9 and 7.8". */
  protected readonly description = computed(() =>
    this.details()
      .map((line, i) => (i === 0 ? line : line.charAt(0).toLowerCase() + line.slice(1)))
      .join(', '),
  );

  /** The kind of pointer of the last press: a mouse click is left alone (hover shows the popover). */
  private pointer = '';

  protected pressed(event: PointerEvent): void {
    this.pointer = event.pointerType ?? '';
  }

  /** A tap (or, on the button, Enter) toggles the popover; inside a link it doesn't follow the link then. */
  protected clicked(event: MouseEvent, tooltip: MatTooltip): void {
    const pointer = this.pointer;
    this.pointer = '';
    if (this.inLink()) {
      // only a tap: a click with the mouse (or anything else) opens the entry
      if (pointer !== 'touch' && pointer !== 'pen') return;
      event.preventDefault();
      event.stopPropagation();
    } else if (pointer === 'mouse') {
      return;
    }
    tooltip.toggle();
  }
}
