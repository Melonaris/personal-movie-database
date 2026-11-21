import { ChangeDetectionStrategy, Component, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { RouterLink } from '@angular/router';
import { CastRole, CastRoleChange, Person } from '../../models/cast.model';
import { episodesText } from '../../utils/cast';
import { ItemBadgeComponent } from '../item-badge/item-badge.component';
import { PersonOptionsComponent } from '../person-options/person-options.component';
import { PersonPictureComponent } from '../person-picture/person-picture.component';

/** A role edit to save. */
export interface RoleEdit {
  role: CastRole;
  change: CastRoleChange;
}

/** A picture to set (a URL) or remove (null). */
export interface PictureEdit {
  person: Person;
  pictureUrl: string | null;
}

/** An actor option to save (the full build's `person-options`). */
export interface PersonOptionsEdit {
  person: Person;
  change: object;
}

/**
 * The Cast section of the entry page (step 13): per role the actor's picture (or the clickable stand-in), the name
 * (linking to the person page, decision D1), "as <character>", a voice mark and, for series, the episode count; *Edit* (character
 * and Voice, Save / Cancel) and *Remove*. Emits every change; the page saves it. Inputs and outputs only.
 */
@Component({
  selector: 'app-cast-list',
  imports: [
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatInputModule,
    RouterLink,
    ItemBadgeComponent,
    PersonOptionsComponent,
    PersonPictureComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './cast-list.component.html',
  styleUrl: './cast-list.component.scss',
})
export class CastListComponent {
  readonly roles = input<CastRole[]>([]);
  /** The entry has a TMDB id (the empty text points to the comparison screen). */
  readonly fromTmdb = input(false);
  readonly busy = input(false);
  /** The server's message for the last picture change, by actor id. */
  readonly pictureErrors = input<Record<string, string>>({});

  readonly edited = output<RoleEdit>();
  readonly removed = output<CastRole>();
  readonly pictureChange = output<PictureEdit>();
  readonly optionsChange = output<PersonOptionsEdit>();

  protected readonly editingId = signal<string | null>(null);
  protected readonly draftCharacter = signal('');
  protected readonly draftVoice = signal(false);

  protected episodes(role: CastRole): string | null {
    return role.episodeCount === undefined ? null : episodesText(role.episodeCount);
  }

  edit(role: CastRole): void {
    this.editingId.set(role.id);
    this.draftCharacter.set(role.character ?? '');
    this.draftVoice.set(role.voice);
  }

  cancel(): void {
    this.editingId.set(null);
  }

  save(role: CastRole): void {
    const character = this.draftCharacter().trim();
    this.edited.emit({ role, change: { character: character || null, voice: this.draftVoice() } });
    this.editingId.set(null);
  }
}
