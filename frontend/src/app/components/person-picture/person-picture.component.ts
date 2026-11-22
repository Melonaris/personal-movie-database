import { ChangeDetectionStrategy, Component, computed, input, linkedSignal, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { Person } from '../../models/cast.model';
import { PICTURE_URL_MESSAGE, checkedPictureUrl, tmdbProfileUrl } from '../../utils/picture-url';

/**
 * An actor's picture (step 13, plan.md → Feature 5 "Pictures by URL"): the image from the URL the user gave
 * (`referrerpolicy="no-referrer"`, lazy, the name as `alt`), or a stand-in (a neutral person icon) as a button that
 * opens the URL input. A broken image falls back to the stand-in, whose input then starts from the broken URL. With a
 * picture: *Change picture* and *Remove picture*. Emits the URL to set, or null to remove; saves nothing itself.
 * Inputs and outputs only.
 *
 * Decision D3 (the user's design): when the actor has a TMDB profile photo, the open input previews it in greyscale
 * with three choices: *Use TMDB photo* (the picture becomes that URL), *Keep empty* / *Cancel* (nothing changes) or
 * your own URL. Nothing is applied without the choice; the chosen picture then shows everywhere, in colour.
 *
 * With `editable` false (the thumbnail of the picture on request in the actor suggestions, review R55b) it only shows:
 * the image, or the same stand-in graphic (not a button) when it fails to load; no input, no actions.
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
  /** False: only the picture (or the stand-in), nothing to change. */
  readonly editable = input(true);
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
  /** TMDB's photo did not load (it is left out then). */
  protected readonly previewFailed = signal(false);
  /**
   * Decision D3: TMDB's profile photo, offered in the open input as a greyscale preview (in the DOM only while the
   * input is open, so nothing loads before); not when it is the picture already.
   */
  protected readonly tmdbPhoto = computed(() => {
    const url = tmdbProfileUrl(this.person().tmdbProfilePath);
    return url && !this.previewFailed() && url !== this.person().pictureUrl ? url : null;
  });

  /** Opens the URL input, starting from the current (or broken) URL. */
  open(): void {
    this.draft.set(this.person().pictureUrl ?? '');
    this.localError.set(null);
    this.previewFailed.set(false);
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
