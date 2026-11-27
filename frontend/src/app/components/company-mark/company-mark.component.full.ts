import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { CompanyListItem } from '../../models/company.model';

/**
 * Full build only: a hidden studio's or network's card is shaded and carries an eye-off mark with its "Hidden" text (only full
 * sessions get the `hidden` property). Drawn inside the card's link, so the shade covers the whole card behind the text.
 */
@Component({
  selector: 'app-company-mark',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './company-mark.component.full.html',
  styleUrl: './company-mark.component.full.scss',
})
export class CompanyMarkComponent {
  /** The genre's row. */
  readonly item = input<CompanyListItem | null>(null);

  protected readonly hidden = computed(() => (this.item()?.label as { hidden?: unknown } | undefined)?.hidden === true);
}
