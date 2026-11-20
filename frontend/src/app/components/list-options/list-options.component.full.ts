import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { FieldDef } from '../../models/field.model';
import { isEntryOption } from '../../utils/entry-options';

/**
 * Full build only: the "Only hidden" filter of the library list (`GET /api/entries?hidden=true`). Rendered only when the
 * session's field list has the `hidden` field (only full sessions get it).
 */
@Component({
  selector: 'app-list-options',
  imports: [MatSlideToggleModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './list-options.component.full.html',
})
export class ListOptionsComponent {
  /** All fields from /api/fields. */
  readonly fields = input<FieldDef[]>([]);
  /** The extra list parameters (name → value) after the user changed a filter. */
  readonly changed = output<Record<string, string>>();

  protected readonly canHide = computed(() => this.fields().some(isEntryOption));
  protected readonly onlyHidden = signal(false);

  protected toggle(onlyHidden: boolean): void {
    this.onlyHidden.set(onlyHidden);
    this.changed.emit(onlyHidden ? { hidden: 'true' } : {});
  }
}
