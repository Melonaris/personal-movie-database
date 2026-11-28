import { ChangeDetectionStrategy, Component } from '@angular/core';
import { MatDialogConfig } from '@angular/material/dialog';
import { HideConflict } from '../../utils/entry-hide';

/** What the warning needs: the entry's title and the refusal it answers. */
export interface EntryHideWarningData {
  title: string;
  conflict: HideConflict;
}

/** What the warning closes with: `true` to send the change again over the collections; nothing is Cancel. */
export type EntryHideWarningResult = true | undefined;

/** The config an opener passes to `MatDialog.open`. */
export function entryHideWarningConfig(data: EntryHideWarningData): MatDialogConfig<EntryHideWarningData> {
  return { data };
}

/**
 * The warning that an entry is in collections it must not be in (docs/plan.md → Feature 20). The normal build never
 * gets the refusal, so this stand-in is never opened and draws nothing; the full build replaces it by
 * `entry-hide-warning.component.full.ts` (docs/architecture.md → "Normal and full build").
 */
@Component({
  selector: 'app-entry-hide-warning',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './entry-hide-warning.component.html',
  styleUrl: './entry-hide-warning.component.scss',
})
export class EntryHideWarningComponent {}
