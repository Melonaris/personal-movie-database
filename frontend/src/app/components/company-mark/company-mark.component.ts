import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { CompanyListItem } from '../../models/company.model';

/**
 * A studio's or network's mark on its card of the Studios & Networks page. The normal build draws none; the full build replaces this stand-in
 * by `company-mark.component.full.ts` (docs/architecture.md → "Normal and full build").
 */
@Component({
  selector: 'app-company-mark',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './company-mark.component.html',
  styleUrl: './company-mark.component.scss',
})
export class CompanyMarkComponent {
  /** The row. */
  readonly item = input<CompanyListItem | null>(null);
}
