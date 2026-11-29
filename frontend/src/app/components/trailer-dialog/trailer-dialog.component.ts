import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { embedUrl } from '../../utils/trailer-link';

/** What the overlay plays: a YouTube trailer key (never a URL, never a Dailymotion key), and the title it belongs to, if known. */
export interface TrailerDialogData {
  key: string;
  title?: string;
}

/** The overlay's heading and accessible name: "Trailer: Heat", or "Trailer". */
export function trailerHeading(title: string | null | undefined): string {
  const t = title?.trim();
  return t ? `Trailer: ${t}` : 'Trailer';
}

/**
 * The trailer overlay (step 16, plan.md → Feature 7 "Screens"): an Angular Material dialog with YouTube's no-cookie
 * embed in an iframe and a close button (Escape and a click on the backdrop close it too). Closing destroys the
 * iframe, which stops playback. Only ever gets YouTube keys: a Dailymotion trailer opens Dailymotion's page in a new
 * tab instead (step 29.7). Opened only through `services/trailer.service.ts`; its one input is the dialog data
 * (Material's way of handing a dialog its input).
 *
 * One of the two places that bypass Angular's resource-URL sanitizing (the other is the shorts player, step 30): the
 * URL is `embedUrl(key)`, which only accepts an 11-character YouTube key and always points under
 * `YOUTUBE_EMBED_ORIGIN` (`utils/embed-origins`, the frame origins the backend's CSP allows).
 */
@Component({
  selector: 'app-trailer-dialog',
  imports: [MatDialogModule, MatButtonModule, MatIconModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './trailer-dialog.component.html',
  styleUrl: './trailer-dialog.component.scss',
})
export class TrailerDialogComponent {
  private readonly data = inject<TrailerDialogData>(MAT_DIALOG_DATA);

  protected readonly heading = trailerHeading(this.data.title);

  protected readonly src: SafeResourceUrl = inject(DomSanitizer).bypassSecurityTrustResourceUrl(
    embedUrl(this.data.key),
  );
}
