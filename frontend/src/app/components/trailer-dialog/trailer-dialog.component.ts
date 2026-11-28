import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { embedUrl } from '../../utils/trailer-link';

/** What the overlay plays: a stored trailer key of either site (never a URL), and the title it belongs to, if known. */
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
 * The trailer overlay (step 16, plan.md → Feature 7 "Screens"; Dailymotion since step 29, Feature 21): an Angular
 * Material dialog with the trailer's player (YouTube's no-cookie embed or Dailymotion's player) in an iframe and a
 * close button (Escape and a click on the backdrop close it too). Closing destroys the iframe, which stops playback.
 * Opened only through `services/trailer.service.ts`; its one input is the dialog data (Material's way of handing a
 * dialog its input).
 *
 * The one place that bypasses Angular's resource-URL sanitizing: the URL is `embedUrl(key)`, which only accepts a
 * stored trailer key (an 11-character YouTube key or `dailymotion:<id>`) and always points under one of
 * `TRAILER_EMBED_ORIGINS` (the only frame origins the backend's CSP allows).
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
