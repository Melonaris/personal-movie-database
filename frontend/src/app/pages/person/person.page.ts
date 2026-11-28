import { ChangeDetectionStrategy, Component, computed, inject, OnInit, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { ActivatedRoute, Router } from '@angular/router';
import { Observable } from 'rxjs';
import { BreadcrumbComponent } from '../../components/breadcrumb/breadcrumb.component';
import { ItemBadgeComponent } from '../../components/item-badge/item-badge.component';
import { LibraryItemComponent } from '../../components/library-item/library-item.component';
import { PersonOptionsComponent } from '../../components/person-options/person-options.component';
import { PersonPictureComponent } from '../../components/person-picture/person-picture.component';
import { SortSelectComponent, SortSelectOption } from '../../components/sort-select/sort-select.component';
import { CastRole, PersonEntries } from '../../models/cast.model';
import { Entry } from '../../models/entry.model';
import { PersonOptionsService } from '../../services/person-options.service';
import { PersonService } from '../../services/person.service';
import { readableErrors } from '../../utils/api-error';
import { episodesText } from '../../utils/cast';
import { errorsOf } from '../../utils/field-values';

/** The Type dropdown: all entries (the default), only movies or only series. In the URL as `type=movie|series`. */
export type PersonTypeFilter = 'all' | 'movie' | 'series';

const TYPE_OPTIONS: SortSelectOption<PersonTypeFilter>[] = [
  { value: 'all', label: 'All' },
  { value: 'movie', label: 'Movies' },
  { value: 'series', label: 'Series' },
];

/**
 * One actor (decision D1, step 13): the picture (set, change or remove it here too, through the ⋮ menu at the head's
 * right end), the name with the number of entries, the options (the full build's Hidden toggle button), the Type dropdown, and every entry the session can see as a poster wall (the library's cards), each card
 * with the actor's roles there and linking to its entry page. An actor the session can't see is "not found", like a
 * nonexistent one.
 */
@Component({
  selector: 'app-person-page',
  imports: [
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    BreadcrumbComponent,
    ItemBadgeComponent,
    LibraryItemComponent,
    PersonOptionsComponent,
    PersonPictureComponent,
    SortSelectComponent,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './person.page.html',
  styleUrl: './person.page.scss',
})
export class PersonPage implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly people = inject(PersonService);
  private readonly personOptions = inject(PersonOptionsService);

  readonly page = signal<PersonEntries<Entry> | null>(null);
  readonly notFound = signal(false);
  readonly pictureError = signal<string | null>(null);
  readonly error = signal<string | null>(null);
  readonly type = signal<PersonTypeFilter>('all');

  protected readonly typeOptions = TYPE_OPTIONS;
  /** The entries of the chosen type. */
  protected readonly shown = computed(() => {
    const entries = this.page()?.entries ?? [];
    const type = this.type();
    if (type === 'all') return entries;
    const wanted = type === 'movie' ? 'MOVIE' : 'SERIES';
    return entries.filter((item) => item.entry.type === wanted);
  });
  /** "12 entries · 8 movies · 4 series" (the split only when there are both). */
  protected readonly counts = computed(() => {
    const entries = this.page()?.entries ?? [];
    const movies = entries.filter((item) => item.entry.type === 'MOVIE').length;
    const series = entries.length - movies;
    const parts = [plural(entries.length, 'entry', 'entries')];
    if (movies && series) parts.push(plural(movies, 'movie', 'movies'), plural(series, 'series', 'series'));
    return parts.join(' · ');
  });
  private id = '';

  ngOnInit(): void {
    this.id = this.route.snapshot.paramMap.get('id') ?? '';
    const type = this.route.snapshot.queryParamMap.get('type');
    this.type.set(type === 'movie' || type === 'series' ? type : 'all');
    this.load();
  }

  private load(): void {
    this.people.entries(this.id).subscribe({
      next: (p) => this.page.set(p),
      error: () => this.notFound.set(true),
    });
  }

  /** The Type dropdown; the URL keeps the choice (replaced, so Back still leaves the page). */
  setType(type: PersonTypeFilter): void {
    this.type.set(type);
    void this.router.navigate([], {
      relativeTo: this.route,
      queryParams: { type: type === 'all' ? null : type },
      queryParamsHandling: 'merge',
      replaceUrl: true,
    });
  }

  /** The actor's roles in one entry, for its card: "as Mandrake, as Dr. Strangelove · voice". */
  protected rolesText(roles: Omit<CastRole, 'person'>[]): string {
    return roles.map((role) => this.roleText(role)).join(', ');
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

function plural(count: number, one: string, many: string): string {
  return `${count} ${count === 1 ? one : many}`;
}
