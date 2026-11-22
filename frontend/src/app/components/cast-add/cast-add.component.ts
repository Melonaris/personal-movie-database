import { ChangeDetectionStrategy, Component, DestroyRef, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatAutocompleteModule } from '@angular/material/autocomplete';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { debounceTime, distinctUntilChanged, Subject } from 'rxjs';
import { NewRoleRequest, Person } from '../../models/cast.model';
import { suggestionPictures } from '../../utils/suggestion-pictures';
import { ItemBadgeComponent } from '../item-badge/item-badge.component';
import { SuggestionPictureComponent } from '../suggestion-picture/suggestion-picture.component';

/**
 * Adding an actor by hand (decision D4, step 13), also on entries without a TMDB id: an actor input with suggestions
 * (the page asks for them with the typed text; picking one adds that actor, typing a new name creates a new actor),
 * the character and Voice. Emits the request; the page saves it. Inputs and outputs only.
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
  /** The typed actor name, debounced (the page asks for suggestions). */
  readonly search = output<string>();
  readonly added = output<NewRoleRequest>();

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

  /** Emits the request; returns whether there was an actor to add. */
  submit(): boolean {
    const name = this.name().trim();
    const picked = this.picked();
    if (!picked && !name) {
      return false;
    }
    const character = this.character().trim();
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
