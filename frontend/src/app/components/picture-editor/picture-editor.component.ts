import {
  ChangeDetectionStrategy,
  Component,
  computed,
  input,
  linkedSignal,
  output,
  signal,
  untracked,
} from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { Person } from '../../models/cast.model';
import { PICTURE_URL_MESSAGE, checkedPictureUrl, tmdbProfileUrl } from '../../utils/picture-url';

/**
 * The picture input of an actor (decision D3, plan.md → Feature 5; its own component since step 22, so the person
 * picture's inline input and the Actors page's dialog share the rules): when the actor has a TMDB profile photo, a
 * greyscale preview of it with *Use TMDB photo*; the URL input (starting from the current, or broken, picture URL) with
 * the URL rule (`utils/picture-url.ts`) and *Save*; and *Keep empty* (no picture yet) or *Cancel* (has one). TMDB's
 * photo is in the DOM only while the editor is, so nothing loads before; one that fails to load is left out. Emits
 * the chosen URL or the cancel; saves nothing itself. Inputs and outputs only.
 */
@Component({
  selector: 'app-picture-editor',
  imports: [MatButtonModule, MatFormFieldModule, MatInputModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './picture-editor.component.html',
  styleUrl: './picture-editor.component.scss',
})
export class PictureEditorComponent {
  readonly person = input.required<Person>();
  /** A message from outside (the server's answer to the last save), shown when the input has no error of its own. */
  readonly error = input<string | null>(null);
  /** The URL input's label. */
  readonly urlLabel = input('Picture URL');
  /** Disables the choices while a save runs. */
  readonly busy = input(false);
  /** The URL to set: TMDB's photo or the typed URL (trimmed, following the rule). */
  readonly chosen = output<string>();
  /** "Keep empty" / "Cancel": nothing changes. */
  readonly cancelled = output<void>();

  /**
   * The URL input's text; starts from the current (or broken) picture URL. Linked to the actor's id, not the object:
   * a reload of the same actor (a new `person` object) keeps what was typed. The source is a `computed`, whose
   * equality stops a new object with the same id, and the computation reads the person untracked: a plain function
   * or a tracked read there would link the draft to the object again (both run in the linked signal's context).
   */
  private readonly personId = computed(() => this.person().id);
  protected readonly draft = linkedSignal({
    source: this.personId,
    computation: () => untracked(() => this.person().pictureUrl ?? ''),
  });
  protected readonly localError = signal<string | null>(null);
  /** TMDB's photo did not load (it is left out then). */
  protected readonly previewFailed = signal(false);
  /** TMDB's profile photo as a greyscale preview; not when it is the picture already. */
  protected readonly tmdbPhoto = computed(() => {
    const url = tmdbProfileUrl(this.person().tmdbProfilePath);
    return url && !this.previewFailed() && url !== this.person().pictureUrl ? url : null;
  });
  protected readonly message = computed(() => this.localError() ?? this.error());

  /** Chooses the typed URL, if it follows the rule; false (and the message) otherwise. */
  save(): boolean {
    const url = checkedPictureUrl(this.draft());
    if (!url) {
      this.localError.set(PICTURE_URL_MESSAGE);
      return false;
    }
    this.localError.set(null);
    this.chosen.emit(url);
    return true;
  }

  protected use(url: string): void {
    this.localError.set(null);
    this.chosen.emit(url);
  }

  protected cancel(): void {
    this.localError.set(null);
    this.cancelled.emit();
  }

  protected typed(event: Event): void {
    this.draft.set((event.target as HTMLInputElement).value);
  }
}
