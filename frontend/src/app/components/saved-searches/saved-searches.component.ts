import { ChangeDetectionStrategy, Component, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { SavedSearch } from '../../models/search.model';

/**
 * The saved searches: pick one to load it into the query builder, delete it, or save the current search under a
 * name. Inputs and outputs only; the page talks to the service.
 */
@Component({
  selector: 'app-saved-searches',
  imports: [MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './saved-searches.component.html',
  styleUrl: './saved-searches.component.scss',
})
export class SavedSearchesComponent {
  readonly searches = input<SavedSearch[]>([]);
  /** The user picked a saved search to load. */
  readonly load = output<SavedSearch>();
  readonly remove = output<SavedSearch>();
  /** The user wants to save the current search under this (trimmed, non-empty) name. */
  readonly save = output<string>();

  protected readonly name = signal('');

  protected setName(event: Event): void {
    this.name.set((event.target as HTMLInputElement).value);
  }

  protected submit(): void {
    const name = this.name().trim();
    if (name === '') return;
    this.save.emit(name);
    this.name.set('');
  }
}
