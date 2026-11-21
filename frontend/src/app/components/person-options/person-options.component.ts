import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';

/**
 * Extra options of an actor (step 13), shown with the entry page's cast and the person page. The normal build has
 * none; the full build replaces this stand-in by `person-options.component.full.ts` (docs/architecture.md → "Normal
 * and full build"). The page saves what {@link changed} emits through `PersonOptionsService`.
 */
@Component({
  selector: 'app-person-options',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './person-options.component.html',
  styleUrl: './person-options.component.scss',
})
export class PersonOptionsComponent {
  /** The actor the options belong to. */
  readonly person = input<unknown>(null);
  /** The user changed an option: the properties to save. */
  readonly changed = output<object>();
}
