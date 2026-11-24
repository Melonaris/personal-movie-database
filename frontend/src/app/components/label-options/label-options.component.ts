import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';

/**
 * Extra options of a studio or network (review R113), shown beside each of its chips on the detail page. The normal
 * build has none; the full build replaces this stand-in by `label-options.component.full.ts` (docs/architecture.md →
 * "Normal and full build"). The page saves what {@link changed} emits through `LabelOptionsService`.
 */
@Component({
  selector: 'app-label-options',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './label-options.component.html',
  styleUrl: './label-options.component.scss',
})
export class LabelOptionsComponent {
  /** The label the options belong to. */
  readonly label = input<unknown>(null);
  /** The user changed an option: the properties to save. */
  readonly changed = output<object>();
}
