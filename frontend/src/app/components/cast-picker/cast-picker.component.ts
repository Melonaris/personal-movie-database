import { ChangeDetectionStrategy, Component, computed, effect, input, output, signal, untracked } from '@angular/core';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { CastPick, TmdbCastMember } from '../../models/cast.model';
import { CastPickRow, PickState, castRows, episodesText, picksOf, startState } from '../../utils/cast';

/**
 * The Cast section of the TMDB preview and the comparison screen (step 13): TMDB's first 20 actors, per role one row
 * with an *Attach* checkbox (nothing ticked), the character as an input (TMDB's text without "(voice)"), a *Voice*
 * checkbox (TMDB's suggestion) and, for series, the episode count. Roles the entry already has show "attached"
 * instead of a checkbox. Emits the ticked rows as `addCast` items on every change. Inputs and outputs only.
 */
@Component({
  selector: 'app-cast-picker',
  imports: [MatCheckboxModule, MatFormFieldModule, MatInputModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './cast-picker.component.html',
  styleUrl: './cast-picker.component.scss',
})
export class CastPickerComponent {
  readonly cast = input<TmdbCastMember[]>([]);
  /** The role keys the entry already has (the comparison screen). */
  readonly attached = input<string[]>([]);
  /** The ticked roles, after every change. */
  readonly picksChange = output<CastPick[]>();

  protected readonly actors = computed(() => castRows(this.cast(), this.attached()));
  private readonly state = signal<Record<string, PickState>>({});

  constructor() {
    // a new cast starts over: nothing ticked
    effect(() => {
      this.actors();
      untracked(() => this.state.set({}));
    });
  }

  protected stateOf(row: CastPickRow): PickState {
    return this.state()[row.key] ?? startState(row);
  }

  protected episodes(row: CastPickRow): string | null {
    return row.episodeCount === undefined ? null : episodesText(row.episodeCount);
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
    this.picksChange.emit(picksOf(this.actors(), this.state()));
  }
}
