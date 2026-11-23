import { ChangeDetectionStrategy, Component, input, model } from '@angular/core';

let nextId = 0;

/**
 * The Season and Episode inputs of a new watchthrough (decision U7, plan.md → Feature 9 "Add dialog"): two small plain
 * number inputs (30 px), shown while the status Watching is picked, 1 and 1 unless overwritten. The texts stay as typed
 * (`season` and `episode` two-way); the parent checks them (`utils/watch-format.startProgressOf`) and shows the error
 * under its row. Used by the Check step (step 18.10) and Add by hand (18.11). Inputs and outputs only.
 */
@Component({
  selector: 'app-start-progress',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './start-progress.component.html',
  styleUrl: './start-progress.component.scss',
})
export class StartProgressComponent {
  readonly season = model('1');
  readonly episode = model('1');
  /** Marks both inputs invalid (`aria-invalid`) while the parent shows a problem. */
  readonly invalid = input(false);
  /** The id of the parent's error text, for `aria-describedby`. */
  readonly describedBy = input<string | null>(null);

  protected readonly id = `start-progress-${nextId++}`;

  protected text(event: Event): string {
    return (event.target as HTMLInputElement).value;
  }
}
