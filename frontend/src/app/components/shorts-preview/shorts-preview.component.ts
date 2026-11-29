import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogConfig, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { ShortPreviewRequest } from '../../models/short.model';
import { ShortsPlayerComponent } from '../shorts-player/shorts-player.component';

/** The size of the preview dialog: the 9:16 player and its head. */
export function shortsPreviewConfig(data: ShortPreviewRequest): MatDialogConfig<ShortPreviewRequest> {
  return {
    data,
    width: '302px',
    maxWidth: 'calc(100vw - 32px)',
    ariaLabel: `Short: ${data.title ?? 'preview'}`,
    autoFocus: 'dialog',
    restoreFocus: true,
  };
}

/**
 * Plays one short that is on no entry yet (plan.md → Feature 22 "While creating"), to check that it works: dialog
 * content with the shorts player (it starts by itself; YouTube's own message shows when it can't be played) and a close
 * button. Closing destroys the frame, which stops playback.
 */
@Component({
  selector: 'app-shorts-preview',
  imports: [MatButtonModule, MatDialogModule, MatIconModule, ShortsPlayerComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './shorts-preview.component.html',
  styleUrl: './shorts-preview.component.scss',
})
export class ShortsPreviewComponent {
  protected readonly data = inject<ShortPreviewRequest>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<ShortsPreviewComponent>>(MatDialogRef);

  protected close(): void {
    this.ref.close();
  }
}
