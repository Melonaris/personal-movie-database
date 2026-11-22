import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

/** The statuses a pill shows (the library shows Watchlist and Watching only; Watched is for the add flow's Preview). */
export type PillStatus = 'watchlist' | 'watching' | 'watched';

/** The pill's text per status: it always carries its text, never colour alone. */
export const PILL_TEXT: Record<PillStatus, string> = {
  watchlist: 'Watchlist',
  watching: 'Watching',
  watched: 'Watched',
};

/** A small coloured pill with an entry's status (plan.md → Feature 9 "Status pills"). Inputs only. */
@Component({
  selector: 'app-status-pill',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './status-pill.component.html',
  styleUrl: './status-pill.component.scss',
  host: { '[attr.data-status]': 'status()' },
})
export class StatusPillComponent {
  readonly status = input.required<PillStatus>();

  protected readonly text = computed(() => PILL_TEXT[this.status()]);
}
