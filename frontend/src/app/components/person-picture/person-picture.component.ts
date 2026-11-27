import { ChangeDetectionStrategy, Component, computed, input, linkedSignal, output, signal, viewChild } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { Person } from '../../models/cast.model';
import { PictureEditorComponent } from '../picture-editor/picture-editor.component';

/**
 * An actor's picture (step 13, plan.md → Feature 5 "Pictures by URL"): the image from the URL the user gave
 * (`referrerpolicy="no-referrer"`, lazy, the name as `alt`), or a stand-in (a neutral person icon) as a button that
 * opens the URL input. A broken image falls back to the stand-in, whose input then starts from the broken URL. With a
 * picture: *Change picture* and *Remove picture*. Emits the URL to set, or null to remove; saves nothing itself.
 * Inputs and outputs only.
 *
 * Decision D3 (the user's design): when the actor has a TMDB profile photo, the open input previews it in greyscale
 * with three choices: *Use TMDB photo* (the picture becomes that URL), *Keep empty* / *Cancel* (nothing changes) or
 * your own URL. Nothing is applied without the choice; the chosen picture then shows everywhere, in colour. The input
 * itself is `components/picture-editor` (step 22), which the Actors page's dialog uses too.
 *
 * With `editable` false (the thumbnail of the picture on request in the actor suggestions, review R55b) it only shows:
 * the image, or the same stand-in graphic (not a button) when it fails to load; no input, no actions.
 */
@Component({
  selector: 'app-person-picture',
  imports: [MatButtonModule, MatIconModule, PictureEditorComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './person-picture.component.html',
  styleUrl: './person-picture.component.scss',
})
export class PersonPictureComponent {
  readonly person = input.required<Person>();
  /** False: only the picture (or the stand-in), nothing to change. */
  readonly editable = input(true);
  /**
   * Whether *Change picture* and *Remove picture* show beside the picture. False where the page offers them itself
   * (the actor page's ⋮ menu calls {@link open} and {@link remove}).
   */
  readonly actions = input(true);
  /** The server's message for the last change, if it failed. */
  readonly error = input<string | null>(null);
  /** The URL to set, or null to remove the picture. */
  readonly pictureChange = output<string | null>();

  /** The image failed to load (starts over when the URL changes). */
  protected readonly broken = linkedSignal({ source: () => this.person().pictureUrl, computation: () => false });
  protected readonly showImage = computed(() => !!this.person().pictureUrl && !this.broken());
  protected readonly editing = signal(false);
  private readonly editor = viewChild(PictureEditorComponent);

  /** Opens the URL input, starting from the current (or broken) URL. */
  open(): void {
    this.editing.set(true);
  }

  /** Closes the input without a change ("Keep empty" / "Cancel"). */
  close(): void {
    this.editing.set(false);
  }

  /** Sets the typed URL, if it follows the rule (the open input's Save). */
  save(): boolean {
    return this.editor()?.save() ?? false;
  }

  remove(): void {
    this.editing.set(false);
    this.pictureChange.emit(null);
  }

  protected use(url: string): void {
    this.editing.set(false);
    this.pictureChange.emit(url);
  }

  protected failed(): void {
    this.broken.set(true);
  }
}
