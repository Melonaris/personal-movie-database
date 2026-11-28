import { ChangeDetectionStrategy, Component, ElementRef, input, output, viewChildren } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';

/** One tab: its id, its text, an optional count after the text, and an optional marker (a dot) with its spoken text. */
export interface TabItem {
  id: string;
  label: string;
  /** Shown after the label ("Cast 12"); none when null or absent. */
  count?: number | null;
  /** A small dot after the label; the text is what a screen reader says instead ("needs input"). */
  marker?: string | null;
  /** The group the tab belongs to: a divider sits between two groups (step 29); none = no group. */
  group?: 'entry' | 'own' | null;
  /** A Material Symbols name shown before the label (decorative); none when null or absent. */
  icon?: string | null;
}

/** The id of a tab's button, for the panel's `aria-labelledby`. */
export function tabId(prefix: string, id: string): string {
  return `${prefix}-tab-${id}`;
}

/** The id the tab's panel must carry, named by the tab's `aria-controls`. */
export function tabPanelId(prefix: string, id: string): string {
  return `${prefix}-panel-${id}`;
}

/**
 * A row of tabs (step 26, plan.md → Feature 18 "Tabs"): an accessible tablist whose page renders the selected tab's
 * panel (`role="tabpanel"`, `id` {@link tabPanelId}, `aria-labelledby` {@link tabId}). A click or the arrow keys,
 * Home and End select a tab (automatic activation, wrapping at the ends) and focus it; only the selected tab is in
 * the tab order. On a phone the row scrolls sideways. The look: inactive tabs plain text; the selected tab outlined on
 * top and sides with rounded top corners, its outline flowing through curved feet into the line under the row, which
 * breaks under it. Inputs and outputs only: the page owns the selection.
 */
@Component({
  selector: 'app-tab-strip',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [MatIconModule],
  templateUrl: './tab-strip.component.html',
  styleUrl: './tab-strip.component.scss',
})
export class TabStripComponent {
  readonly tabs = input.required<TabItem[]>();
  /** The selected tab's id. */
  readonly selected = input.required<string>();
  /** The tablist's accessible name. */
  readonly label = input.required<string>();
  /** The start of the tabs' and panels' element ids (unique on the page). */
  readonly idPrefix = input.required<string>();
  /** A tab was picked (click or keyboard): its id. */
  readonly selectedChange = output<string>();

  private readonly buttons = viewChildren<ElementRef<HTMLButtonElement>>('tabButton');

  protected readonly tabId = tabId;
  protected readonly tabPanelId = tabPanelId;

  protected pick(id: string): void {
    if (id !== this.selected()) this.selectedChange.emit(id);
  }

  /** Arrow keys move to the previous or next tab (wrapping), Home and End to the first and last; each selects it. */
  protected onKey(event: KeyboardEvent): void {
    const tabs = this.tabs();
    if (tabs.length === 0) return;
    const at = Math.max(
      0,
      tabs.findIndex((t) => t.id === this.selected()),
    );
    let next: number;
    switch (event.key) {
      case 'ArrowRight':
        next = (at + 1) % tabs.length;
        break;
      case 'ArrowLeft':
        next = (at - 1 + tabs.length) % tabs.length;
        break;
      case 'Home':
        next = 0;
        break;
      case 'End':
        next = tabs.length - 1;
        break;
      default:
        return;
    }
    event.preventDefault();
    this.pick(tabs[next].id);
    this.buttons()[next]?.nativeElement.focus();
  }
}
