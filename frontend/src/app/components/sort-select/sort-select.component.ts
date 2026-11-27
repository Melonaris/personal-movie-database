import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatSelectModule } from '@angular/material/select';

/** One choice of a {@link SortSelectComponent}. */
export interface SortSelectOption<T extends string = string> {
  value: T;
  label: string;
}

/**
 * The Sort dropdown of the Actors, Genres and Tags pages: one size everywhere (150 px wide, 40 px high, 14 px text, as
 * the library's Sort). The page places it; it is an item of the page's row, pushed to the right end.
 */
@Component({
  selector: 'app-sort-select',
  imports: [MatFormFieldModule, MatSelectModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './sort-select.component.html',
  styleUrl: './sort-select.component.scss',
})
export class SortSelectComponent<T extends string = string> {
  readonly options = input.required<readonly SortSelectOption<T>[]>();
  readonly value = input.required<T>();
  /** The field label and accessible name (Sort by default; the Studios & Networks page also uses it for its kind). */
  readonly label = input('Sort');
  /** The select's own class, for tests and styles. */
  readonly selectClass = input('sort-select');
  readonly changed = output<T>();
}
