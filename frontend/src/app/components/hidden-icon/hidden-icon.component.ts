import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';

/**
 * The full-mode marker on hidden entries, tags and genres (an eye-off icon). Renders nothing unless the item has
 * `hidden: true`, which only full-mode responses can contain, so normal mode never shows it.
 */
@Component({
  selector: 'app-hidden-icon',
  imports: [MatIconModule, MatTooltipModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './hidden-icon.component.html',
  styleUrl: './hidden-icon.component.scss',
})
export class HiddenIconComponent {
  readonly item = input<{ hidden?: boolean } | null | undefined>(null);
  protected readonly show = computed(() => this.item()?.hidden === true);
}
