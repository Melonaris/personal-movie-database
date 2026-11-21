import { ChangeDetectionStrategy, Component, computed, input, linkedSignal, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { Person } from '../../models/cast.model';
import { PICTURE_URL_MESSAGE, checkedPictureUrl } from '../../utils/picture-url';

/**
 * An actor's picture (step 13, plan.md → Feature 5 "Pictures by URL"): the image from the URL the user gave
 * (`referrerpolicy="no-referrer"`, lazy, the name as `alt`), or a stand-in (a neutral person icon) as a button that
 * opens the URL input. A broken image falls back to the stand-in, whose input then starts from the broken URL. With a
 * picture: *Change picture* and *Remove picture*. Emits the URL to set, or null to remove; saves nothing itself.
 * Inputs and outputs only.
 */
@Component({
  selector: 'app-person-picture',
  imports: [MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './person-picture.component.html',
  styleUrl: './person-picture.component.scss',
})
export class PersonPictureComponent {
  readonly person = input.required<Person>();
  /** The server's message for the last change, if it failed. */
  readonly error = input<string | null>(null);
  /** The URL to set, or null to remove the picture. */
  readonly pictureChange = output<string | null>();

  /** The image failed to load (starts over when the URL changes). */
  protected readonly broken = linkedSignal({ source: () => this.person().pictureUrl, computation: () => false });
  protected readonly showImage = computed(() => !!this.person().pictureUrl && !this.broken());
  protected readonly editing = signal(false);
  protected readonly draft = signal('');
  protected readonly localError = signal<string | null>(null);

  /** Opens the URL input, starting from the current (or broken) URL. */
  open(): void {
    this.draft.set(this.person().pictureUrl ?? '');
    this.localError.set(null);
    this.editing.set(true);
  }

  /** Closes the input without a change ("Keep empty" / "Cancel"). */
  close(): void {
    this.editing.set(false);
    this.localError.set(null);
  }

  /** Sets the typed URL, if it follows the rule. */
  save(): boolean {
    const url = checkedPictureUrl(this.draft());
    if (!url) {
      this.localError.set(PICTURE_URL_MESSAGE);
      return false;
    }
    this.use(url);
    return true;
  }

  remove(): void {
    this.editing.set(false);
    this.pictureChange.emit(null);
  }

  protected use(url: string): void {
    this.editing.set(false);
    this.localError.set(null);
    this.pictureChange.emit(url);
  }

  protected failed(): void {
    this.broken.set(true);
  }
}
