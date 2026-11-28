import { ChangeDetectionStrategy, Component } from '@angular/core';
import { MatDialogConfig } from '@angular/material/dialog';
import { SaveConflict } from '../../utils/entry-conflict';

/** What the warning needs: the entry's title and the refusal it answers. */
export interface EntryConflictWarningData {
  title: string;
  conflict: SaveConflict;
}

/** What the warning closes with: `true` to send the change again over the collections; nothing is Cancel. */
export type EntryConflictWarningResult = true | undefined;

/** The config an opener passes to `MatDialog.open`. */
export function entryConflictWarningConfig(data: EntryConflictWarningData): MatDialogConfig<EntryConflictWarningData> {
  return { data };
}

/**
 * The warning that an entry is in collections it must not be in (docs/plan.md → Feature 20). The normal build never
 * gets the refusal, so this stand-in is never opened and draws nothing; the full build replaces it by
 * `entry-conflict-warning.component.full.ts` (docs/architecture.md → "Normal and full build"). Every name of this slot
 * is neutral (step 28.15); the selector is the one that reaches the normal build's code.
 */
@Component({
  selector: 'app-entry-conflict-warning',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './entry-conflict-warning.component.html',
  styleUrl: './entry-conflict-warning.component.scss',
})
export class EntryConflictWarningComponent {}
