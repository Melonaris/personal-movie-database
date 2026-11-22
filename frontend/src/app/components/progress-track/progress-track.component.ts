import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

/**
 * A thin progress bar with the amber gradient (plan.md → Feature 9: a series' episodes in the library, "Task n of m" in
 * Quick fill). `role="progressbar"` with the numbers and a text value; the fill grows with the slow motion token
 * (at once under reduced motion). Inputs only.
 */
@Component({
  selector: 'app-progress-track',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './progress-track.component.html',
  styleUrl: './progress-track.component.scss',
  host: {
    role: 'progressbar',
    'aria-valuemin': '0',
    '[attr.aria-valuemax]': 'max()',
    '[attr.aria-valuenow]': 'now()',
    '[attr.aria-valuetext]': 'valueText()',
    '[attr.aria-label]': 'label()',
  },
})
export class ProgressTrackComponent {
  /** How much is done, from 0 to `max`. */
  readonly value = input.required<number>();
  readonly max = input.required<number>();
  /** The bar's accessible name ("Episodes watched"). */
  readonly label = input.required<string>();
  /** What a screen reader says for the value ("13 of 24 episodes"); by default "<value> of <max>". */
  readonly text = input<string>();

  /** The value within 0 … max. */
  protected readonly now = computed(() => Math.min(Math.max(this.value(), 0), Math.max(this.max(), 0)));
  protected readonly valueText = computed(() => this.text() ?? `${this.now()} of ${this.max()}`);
  /** The filled share in per cent (0 without a maximum). */
  protected readonly percent = computed(() => (this.max() > 0 ? (this.now() / this.max()) * 100 : 0));
}
