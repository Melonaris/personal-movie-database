import { ChangeDetectionStrategy, Component, computed, effect, input, model, output, signal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { FieldDef, FieldValue } from '../../models/field.model';
import { inputText, parseInput } from '../../utils/field-format';
import { MISSING } from '../../utils/field-values';
import { TRAILER_LINK_ERROR, trailerKey, trimLink } from '../../utils/trailer-link';

/**
 * The input of the TRAILER field (step 16): a YouTube link as typed. The value is {state:'KNOWN', value: key} for an
 * accepted link or key, KNOWN with the raw text for anything else (the form's validation reports it), and MISSING
 * when empty (clearing the input clears the trailer). A stored key shows as its watch link. Never "unknown".
 *
 * "Preview" emits the key of the text as currently typed (nothing is saved); it is disabled while the text is empty or
 * no accepted link. Inputs and outputs only: the page opens the overlay.
 */
@Component({
  selector: 'app-trailer-input',
  imports: [MatFormFieldModule, MatInputModule, MatButtonModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './trailer-input.component.html',
  styleUrl: './trailer-input.component.scss',
})
export class TrailerInputComponent {
  readonly field = input.required<FieldDef>();
  readonly value = model<FieldValue>(MISSING);
  /** The key to play, from "Preview". */
  readonly preview = output<string>();

  /** The text as typed; follows `value` only when that changes from outside (not while typing). */
  protected readonly text = signal('');

  protected readonly key = computed(() => trailerKey(this.text()));

  protected readonly invalid = computed(() => trimLink(this.text()) !== '' && this.key() === null);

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

  protected play(): void {
    const key = this.key();
    if (key) {
      this.preview.emit(key);
    }
  }
}
