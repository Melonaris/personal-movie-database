import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { TagListItem } from '../../models/tag.model';

/**
 * A tag's mark on its card of the Tags page. The normal build draws none; the full build replaces this stand-in
 * by `tag-mark.component.full.ts` (docs/architecture.md → "Normal and full build").
 */
@Component({
  selector: 'app-tag-mark',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './tag-mark.component.html',
  styleUrl: './tag-mark.component.scss',
})
export class TagMarkComponent {
  /** The tag's row. */
  readonly item = input<TagListItem | null>(null);
}
