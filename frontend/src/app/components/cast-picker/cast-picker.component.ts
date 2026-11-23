import { ChangeDetectionStrategy, Component, computed, effect, input, output, signal, untracked } from '@angular/core';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { CastChoice, TmdbCastMember } from '../../models/cast.model';
import { CastPickRow, PickState, castRows, choiceOf, episodesText, startState } from '../../utils/cast';
import { CastPhotoComponent } from '../cast-photo/cast-photo.component';

/**
 * The Cast section of the TMDB preview and the comparison screen (step 13): TMDB's first 20 actors, per role one row
 * with an *Attach* checkbox (nothing ticked), the character as an input (TMDB's text without "(voice)"), a *Voice*
 * checkbox (TMDB's suggestion) and, for series, the episode count. Roles the entry already has (the server marks them
 * with `attachedRoleIds`, review R60) start ticked, with their character and voice fixed (they are edited on the entry
 * page); unticking one removes it on save. Emits `{addCast, removeCast}` on every change. Inputs and outputs only.
 *
 * Step 18.9: the character is a plain text area of one line that grows with its text, so a long role wraps and nothing
 * is cut off. The add flow's Check step asks for `columns` (two columns over the full width, one at phone width) and
 * `photos` (decision U9: each actor's photo on request, `cast-photo`; one open at a time).
 */
@Component({
  selector: 'app-cast-picker',
  imports: [MatCheckboxModule, CastPhotoComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './cast-picker.component.html',
  styleUrl: './cast-picker.component.scss',
})
export class CastPickerComponent {
  readonly cast = input<TmdbCastMember[]>([]);
  /** Two columns over the full width (the Check step); one at phone width. */
  readonly columns = input(false);
  /** Each actor gets its photo button (the Check step, decision U9). */
  readonly photos = input(false);
  /** The newly ticked roles and the unticked attached ones, after every change. */
  readonly choiceChange = output<CastChoice>();

  protected readonly actors = computed(() => castRows(this.cast()));
  private readonly state = signal<Record<string, PickState>>({});
  /** The actor whose photo is open (only one at a time). */
  protected readonly openPhoto = signal<number | null>(null);

  constructor() {
    // a new cast starts over: nothing ticked
    effect(() => {
      this.actors();
      untracked(() => {
        this.state.set({});
        this.openPhoto.set(null);
      });
    });
  }

  protected stateOf(row: CastPickRow): PickState {
    return this.state()[row.key] ?? startState(row);
  }

  protected episodes(row: CastPickRow): string | null {
    return row.episodeCount === undefined ? null : episodesText(row.episodeCount);
  }

  protected setPhoto(tmdbPersonId: number, open: boolean): void {
    this.openPhoto.update((current) => (open ? tmdbPersonId : current === tmdbPersonId ? null : current));
  }

  /** The character as one line (a text area wraps it, but a line break is never part of it). */
  protected oneLine(event: Event): string {
    return (event.target as HTMLTextAreaElement).value.replace(/[\r\n]+/g, ' ');
  }

  setTicked(row: CastPickRow, ticked: boolean): void {
    this.change(row, { ticked });
  }

  setCharacter(row: CastPickRow, character: string): void {
    this.change(row, { character });
  }

  setVoice(row: CastPickRow, voice: boolean): void {
    this.change(row, { voice });
  }

  private change(row: CastPickRow, patch: Partial<PickState>): void {
    this.state.update((s) => ({ ...s, [row.key]: { ...this.stateOf(row), ...patch } }));
    this.choiceChange.emit(choiceOf(this.actors(), this.state()));
  }
}
