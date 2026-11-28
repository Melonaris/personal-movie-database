import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogConfig, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { HideConflict, hideWarningText } from '../../utils/entry-hide';

/** What the warning needs: the entry's title and the refusal it answers. */
export interface EntryHideWarningData {
  title: string;
  conflict: HideConflict;
}

/** What the warning closes with: `true` to send the change again over the collections; nothing is Cancel. */
export type EntryHideWarningResult = true | undefined;

/** The config an opener passes to `MatDialog.open`: 440 px, the focus on Cancel (the safe answer). */
export function entryHideWarningConfig(data: EntryHideWarningData): MatDialogConfig<EntryHideWarningData> {
  return {
    data,
    width: '440px',
    maxWidth: 'calc(100vw - 32px)',
    ariaLabel: `Hide "${data.title}"?`,
    autoFocus: '.cancel',
    restoreFocus: true,
  };
}

/**
 * Full build only: the warning that hiding an entry that is in collections that are not hidden is refused
 * (docs/plan.md → Feature 20, "Hiding an entry that is in collections"). **Cancel** leaves the entry as it is;
 * **Force hidden** closes with `true`, and the opener sends the change again with the refusal's `retry` parameters.
 * The opener makes the calls.
 */
@Component({
  selector: 'app-entry-conflict-warning',
  imports: [MatDialogModule, MatButtonModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './entry-hide-warning.component.full.html',
  styleUrl: './entry-hide-warning.component.full.scss',
})
export class EntryHideWarningComponent {
  private readonly ref = inject<MatDialogRef<EntryHideWarningComponent, EntryHideWarningResult>>(MatDialogRef);
  private readonly data = inject<EntryHideWarningData>(MAT_DIALOG_DATA);

  protected readonly heading = `Hide "${this.data.title}"?`;
  protected readonly text = hideWarningText(this.data.title, this.data.conflict);

  protected cancel(): void {
    this.ref.close();
  }

  protected force(): void {
    this.ref.close(true);
  }
}
