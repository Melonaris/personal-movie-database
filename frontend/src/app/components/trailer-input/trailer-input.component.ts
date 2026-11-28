import { ChangeDetectionStrategy, Component, computed, effect, input, model, output, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { FieldDef, FieldValue } from '../../models/field.model';
import { inputText, parseInput } from '../../utils/field-format';
import { MISSING, UNKNOWN } from '../../utils/field-values';
import { TRAILER_LINK_ERROR, trailerKey, trimLink } from '../../utils/trailer-link';
import { UNKNOWN_TEXT } from '../value-or-unknown/value-or-unknown.component';

/** The trailer input's placeholder when no other is given. */
export const TRAILER_PLACEHOLDER = 'https://www.youtube.com/watch?v=…';

let nextId = 0;

/**
 * The input of the TRAILER field (step 16; Dailymotion since step 29): a YouTube or Dailymotion link as typed. The value is {state:'KNOWN', value: key} for an
 * accepted link or key, KNOWN with the raw text for anything else (the form's validation reports it), and MISSING
 * when empty (clearing the input clears the trailer). A stored key shows as its watch link.
 *
 * "Preview" emits the key of the text as currently typed (nothing is saved); it is disabled while the text is empty or
 * no accepted link. Inputs and outputs only: the page opens the overlay.
 *
 * Since step 18.9 a plain 30 px input (`pmdb-input`). The Check step's row (`inline`, its label in the row) may offer
 * the Unknown tick (`offerUnknown`: ticking it clears and disables the input, which shows "Unknown"), shows TMDB's
 * link flat and read-only in the same input while `taken` (the tick then invisible in its slot), and TMDB's link as
 * the `placeholder` while its switch is off.
 */
@Component({
  selector: 'app-trailer-input',
  imports: [MatButtonModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './trailer-input.component.html',
  styleUrl: './trailer-input.component.scss',
})
export class TrailerInputComponent {
  readonly field = input.required<FieldDef>();
  readonly value = model<FieldValue>(MISSING);
  /** A row of the Check step: no visible label (the row has it). */
  readonly inline = input(false);
  /** The value is taken from TMDB: flat and read-only. */
  readonly taken = input(false);
  /** Shown in the empty input; a sample link when empty. */
  readonly placeholder = input('');
  /** Offers the Unknown tick (the Check step). */
  readonly offerUnknown = input(false);
  /** The key to play, from "Preview". */
  readonly preview = output<string>();

  protected readonly id = `trailer-${nextId++}`;
  protected readonly unknownText = UNKNOWN_TEXT;

  /** The text as typed; follows `value` only when that changes from outside (not while typing). */
  protected readonly text = signal('');

  protected readonly key = computed(() => trailerKey(this.text()));

  protected readonly isUnknown = computed(() => this.value()?.state === 'UNKNOWN');

  protected readonly invalid = computed(() => trimLink(this.text()) !== '' && this.key() === null);

  protected readonly shownPlaceholder = computed(() =>
    this.isUnknown() ? UNKNOWN_TEXT : this.taken() ? '' : this.placeholder() || TRAILER_PLACEHOLDER,
  );

  protected readonly error = TRAILER_LINK_ERROR;

  constructor() {
    effect(() => {
      const v = this.value();
      const field = this.field();
      untracked(() => {
        if (JSON.stringify(parseInput(field, this.text())) !== JSON.stringify(v)) {
          this.text.set(inputText(field, v));
        }
      });
    });
  }

  protected onInput(raw: string): void {
    this.text.set(raw);
    this.value.set(parseInput(this.field(), raw));
  }

  protected onUnknownChange(checked: boolean): void {
    this.text.set('');
    this.value.set(checked ? UNKNOWN : MISSING);
  }

  protected play(): void {
    const key = this.key();
    if (key) {
      this.preview.emit(key);
    }
  }
}
