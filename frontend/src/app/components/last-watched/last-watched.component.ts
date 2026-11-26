import { ChangeDetectionStrategy, Component, input, model } from '@angular/core';
import { LAST_WATCHED_DEFAULT } from '../../utils/add-status';

let nextId = 0;

/**
 * The Last watched date of a new entry added as Watched (plan.md → Watch status and Feature 9 "Add dialog"): one plain
 * date input (30 px), shown while the status Watched is picked, 1 January 2000 unless overwritten. The text stays as
 * typed (`date` two-way); the parent checks it (`utils/add-status.lastWatchedProblem`) and shows the error under its
 * row. Used by the Check step and Add by hand. Inputs and outputs only.
 */
@Component({
  selector: 'app-last-watched',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './last-watched.component.html',
  styleUrl: './last-watched.component.scss',
})
export class LastWatchedComponent {
  readonly date = model(LAST_WATCHED_DEFAULT);
  /** Marks the input invalid (`aria-invalid`) while the parent shows a problem. */
  readonly invalid = input(false);
  /** The id of the parent's error text, for `aria-describedby`. */
  readonly describedBy = input<string | null>(null);

  protected readonly id = `last-watched-${nextId++}`;

  protected text(event: Event): string {
    return (event.target as HTMLInputElement).value;
  }
}
