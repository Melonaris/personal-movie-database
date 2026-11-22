import { ChangeDetectionStrategy, Component, DestroyRef, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { debounceTime, distinctUntilChanged, Subject } from 'rxjs';
import { CastRole, NewRoleRequest, Person } from '../../models/cast.model';
import { existingRole } from '../../utils/character-names';
import { suggestionPictures } from '../../utils/suggestion-pictures';
import { ItemBadgeComponent } from '../item-badge/item-badge.component';
import { SuggestionPictureComponent } from '../suggestion-picture/suggestion-picture.component';

/**
 * Adding an actor by hand (decision D4, step 13), also on entries without a TMDB id: an actor input with suggestions
 * (the page asks for them with the typed text; picking one adds that actor, typing a new name creates a new actor),
 * the character and Voice. Emits the request; the page saves it. Inputs and outputs only.
 *
 * A picked actor with a character the entry already has (the same actor, the same character ignoring case and extra
 * spaces, `utils/character-names`; no character only equals no character) is not emitted: `duplicate` names the role
 * the entry has, the page shows the dialog, and the form keeps its values (D4, the user's follow-up of 2026-11-22). A
 * typed new name is never a duplicate (it creates another actor).
 *
 * Every suggestion row has the picture on request (review R55b, `components/suggestion-picture`): the actor's picture
 * only loads when its icon is clicked; one thumbnail at a time, closed when the list closes or the name is typed.
 */
@Component({
  selector: 'app-cast-add',
  imports: [
    MatAutocompleteModule,
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    ItemBadgeComponent,
    SuggestionPictureComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './cast-add.component.html',
  styleUrl: './cast-add.component.scss',
})
export class CastAddComponent {
  /** Actor suggestions for the last `search`. */
  readonly suggestions = input<Person[]>([]);
  readonly busy = input(false);
  /** The entry's roles as the page shows them, for the duplicate check. */
  readonly roles = input<CastRole[]>([]);
  /** The typed actor name, debounced (the page asks for suggestions). */
  readonly search = output<string>();
  readonly added = output<NewRoleRequest>();
  /** The picked actor and character are already in the cast: the role the entry has (nothing was emitted). */
  readonly duplicate = output<CastRole>();

  protected readonly name = signal('');
  /** The suggestion the user picked (cleared when the name is typed over). */
  protected readonly picked = signal<Person | null>(null);
  protected readonly character = signal('');
  protected readonly voice = signal(false);
  private readonly typed = new Subject<string>();
  protected readonly pictures = suggestionPictures();

  constructor() {
    this.typed
      .pipe(debounceTime(150), distinctUntilChanged(), takeUntilDestroyed(inject(DestroyRef)))
      .subscribe((q) => this.search.emit(q));
  }

  setName(name: string): void {
    this.pictures.close();
    this.name.set(name);
    if (this.picked()?.name !== name) {
      this.picked.set(null);
    }
    this.typed.next(name.trim());
  }

  pick(person: Person): void {
    this.picked.set(person);
    this.name.set(person.name);
  }

  protected displayName = (value: Person | string | null): string =>
    typeof value === 'string' ? value : (value?.name ?? '');

  /** Emits the request; returns whether it did (false without an actor, or for a pair the entry already has). */
  submit(): boolean {
    const name = this.name().trim();
    const picked = this.picked();
    if (!picked && !name) {
      return false;
    }
    const character = this.character().trim();
    const existing = picked ? existingRole(this.roles(), picked.id, character) : undefined;
    if (existing) {
      this.duplicate.emit(existing);
      return false;
    }
    this.added.emit({
      person: picked ? { id: picked.id } : { name },
      character: character || null,
      voice: this.voice(),
    });
    this.name.set('');
    this.picked.set(null);
    this.character.set('');
    this.voice.set(false);
    return true;
  }
}
