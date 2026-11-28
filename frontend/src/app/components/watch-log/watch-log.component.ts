import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { FieldErrors } from '../../models/entry.model';
import { WatchEvent, WatchEventRequest } from '../../models/watch.model';
import { readableErrors } from '../../utils/api-error';
import { localDate } from '../../utils/dates';

/**
 * The watch log of a movie: its viewings, newest first, and a form to log another one (the date defaults to today).
 * Inputs and outputs only; the page calls the watch service and passes the result back in.
 */
@Component({
  selector: 'app-watch-log',
  imports: [MatButtonModule, MatFormFieldModule, MatInputModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './watch-log.component.html',
  styleUrl: './watch-log.component.scss',
})
export class WatchLogComponent {
  readonly events = input<WatchEvent[]>([]);
  readonly busy = input(false);
  /** Field errors of the last request (`watchedOn`, `note`). */
  readonly errors = input<FieldErrors>({});
  protected readonly errorLines = computed(() => readableErrors(this.errors()));
  /** "Log a viewing": a date (never empty) and an optional note. */
  readonly logged = output<WatchEventRequest>();
  readonly removed = output<string>();

  /** Today as the date input wants it (local time). */
  protected today(): string {
    return localDate();
  }

  protected log(date: HTMLInputElement, note: HTMLInputElement): void {
    this.logged.emit({ watchedOn: date.value || this.today(), note: note.value.trim() || undefined });
    note.value = '';
  }
}
