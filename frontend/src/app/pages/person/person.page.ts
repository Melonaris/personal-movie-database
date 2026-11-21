import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { MatListModule } from '@angular/material/list';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { ItemBadgeComponent } from '../../components/item-badge/item-badge.component';
import { PersonOptionsComponent } from '../../components/person-options/person-options.component';
import { PersonPictureComponent } from '../../components/person-picture/person-picture.component';
import { CastRole, PersonEntries } from '../../models/cast.model';
import { Entry } from '../../models/entry.model';
import { PersonOptionsService } from '../../services/person-options.service';
import { PersonService } from '../../services/person.service';
import { readableErrors } from '../../utils/api-error';
import { episodesText } from '../../utils/cast';
import { errorsOf } from '../../utils/field-values';

/**
 * One actor (decision D1, step 13): the picture (set, change or remove it here too), the name, and every entry the
 * session can see with the actor's roles there, each linking to its entry page. An actor the session can't see is
 * "not found", like a nonexistent one.
 */
@Component({
  selector: 'app-person-page',
  imports: [MatListModule, RouterLink, ItemBadgeComponent, PersonOptionsComponent, PersonPictureComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './person.page.html',
  styleUrl: './person.page.scss',
})
export class PersonPage implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly people = inject(PersonService);
  private readonly personOptions = inject(PersonOptionsService);

  readonly page = signal<PersonEntries<Entry> | null>(null);
  readonly notFound = signal(false);
  readonly pictureError = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  private id = '';

  ngOnInit(): void {
    this.id = this.route.snapshot.paramMap.get('id') ?? '';
    this.load();
  }

  private load(): void {
    this.people.entries(this.id).subscribe({
      next: (p) => this.page.set(p),
      error: () => this.notFound.set(true),
    });
  }

  protected year(entry: Entry): string {
    return entry.releaseDate ? ` (${entry.releaseDate.slice(0, 4)})` : '';
  }

  protected roleText(role: Omit<CastRole, 'person'>): string {
    const parts = [role.character ? `as ${role.character}` : 'no character'];
    if (role.voice) parts.push('voice');
    if (role.episodeCount !== undefined) parts.push(episodesText(role.episodeCount));
    return parts.join(' · ');
  }

  changePicture(pictureUrl: string | null): void {
    this.pictureError.set(null);
    const call: Observable<unknown> =
      pictureUrl === null ? this.people.removePicture(this.id) : this.people.setPicture(this.id, pictureUrl);
    call.subscribe({
      next: () => this.load(),
      error: (err: unknown) => this.pictureError.set(readableErrors(errorsOf(err), () => 'Picture URL').join(' ')),
    });
  }

  saveOptions(change: object): void {
    this.error.set(null);
    this.personOptions.save(this.id, change).subscribe({
      next: () => this.load(),
      error: (err: unknown) => this.error.set(readableErrors(errorsOf(err)).join(' ')),
    });
  }
}
