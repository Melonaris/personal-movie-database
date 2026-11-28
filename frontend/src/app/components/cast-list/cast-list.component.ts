import { ChangeDetectionStrategy, Component, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { RouterLink } from '@angular/router';
import { CastRole, CastRoleChange } from '../../models/cast.model';
import { episodesText } from '../../utils/cast';
import { ItemBadgeComponent } from '../item-badge/item-badge.component';
import { PersonPictureComponent } from '../person-picture/person-picture.component';

/** A role edit to save. */
export interface RoleEdit {
  role: CastRole;
  change: CastRoleChange;
}

/**
 * The Cast section of the entry page (step 13): per role the actor's picture (or the stand-in, read-only here), the name
 * (linking to the person page, decision D1), "as <character>", a voice mark and, for series, the episode count. The
 * pen-on-paper icon edits the character name and the voice flag; the trash icon removes the role. Pictures and the actor's hidden
 * state are changed on the actor's page. Emits every change; the page saves it. Inputs and outputs only.
 */
@Component({
  selector: 'app-cast-list',
  imports: [
    MatButtonModule,
    MatCheckboxModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    RouterLink,
    ItemBadgeComponent,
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

  readonly edited = output<RoleEdit>();
  readonly removed = output<CastRole>();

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
