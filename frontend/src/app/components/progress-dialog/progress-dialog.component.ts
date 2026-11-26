import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { Season } from '../../models/tmdb.model';
import { Position, positionText, seasonCount, updateProgressProblem, whole } from '../../utils/quick-actions';

/** What the Update progress dialog needs: the entry's title, where the viewer is (if known) and the series' seasons. */
export interface ProgressDialogData {
  title: string;
  at: Position | null;
  seasons: Season[];
}

let nextId = 0;

/**
 * The library's Update progress dialog (plan.md → Feature 15): the title, where the viewer is and how many seasons the
 * show has, Season and Episode inputs prefilled with the position, Cancel and Save. Save checks the numbers like the
 * entry page's progress input (an episode must exist) and closes the dialog with the new `Position`; the library
 * saves it. Its data is the dialog data (Material's way of handing a dialog its input).
 */
@Component({
  selector: 'app-progress-dialog',
  imports: [MatDialogModule, MatButtonModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './progress-dialog.component.html',
  styleUrl: './progress-dialog.component.scss',
})
export class ProgressDialogComponent {
  private readonly ref = inject<MatDialogRef<ProgressDialogComponent, Position>>(MatDialogRef);
  private readonly data = inject<ProgressDialogData>(MAT_DIALOG_DATA);

  protected readonly id = `progress-dialog-${nextId++}`;
  protected readonly season = signal(String(this.data.at?.season ?? 1));
  protected readonly episode = signal(String(this.data.at?.episode ?? 1));
  /** Set by a Save that was refused: from then on the problem follows the inputs. */
  private readonly tried = signal(false);
  protected readonly problem = computed(() =>
    this.tried() ? updateProgressProblem(this.data.seasons, this.season(), this.episode()) : null,
  );
  /** "Severance · now at S2 E4 · 3 seasons". */
  protected readonly summary = computed(() => {
    const parts = [this.data.title];
    if (this.data.at) parts.push(`now at ${positionText(this.data.at)}`);
    const n = seasonCount(this.data.seasons);
    if (n > 0) parts.push(`${n} ${n === 1 ? 'season' : 'seasons'}`);
    return parts.join(' · ');
  });

  protected text(event: Event): string {
    return (event.target as HTMLInputElement).value;
  }

  protected save(): void {
    this.tried.set(true);
    if (updateProgressProblem(this.data.seasons, this.season(), this.episode()) !== null) return;
    this.ref.close({ season: whole(this.season())!, episode: whole(this.episode())! });
  }

  protected cancel(): void {
    this.ref.close();
  }
}
