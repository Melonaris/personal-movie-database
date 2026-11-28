import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { FieldErrors } from '../../models/entry.model';
import { Season } from '../../models/tmdb.model';
import { StartWatchthroughRequest, Watchthrough, WatchthroughProgressRequest } from '../../models/watch.model';
import { readableErrors } from '../../utils/api-error';
import { localDate } from '../../utils/dates';
import { formatProgress, progressProblem } from '../../utils/watch-format';

/** A progress update for one watchthrough. */
export interface ProgressUpdate {
  id: string;
  progress: WatchthroughProgressRequest;
}

/**
 * The watchthrough panel of a series: the one in progress with its progress ("S2E5 of 8 · 13/24 episodes"), inputs to
 * update it, finish and abandon, or "Start watching" when none is running, and the earlier ones. Progress is checked
 * against the seasons here for instant feedback; the backend checks it again. Inputs and outputs only.
 */
@Component({
  selector: 'app-watchthrough-panel',
  imports: [MatButtonModule, MatFormFieldModule, MatInputModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './watchthrough-panel.component.html',
  styleUrl: './watchthrough-panel.component.scss',
})
export class WatchthroughPanelComponent {
  readonly items = input<Watchthrough[]>([]);
  readonly seasons = input<Season[]>([]);
  readonly busy = input(false);
  /** Field errors of the last request (`currentSeason`, `currentEpisode`, `status`, ...). */
  readonly errors = input<FieldErrors>({});
  protected readonly errorLines = computed(() => readableErrors(this.errors()));
  readonly started = output<StartWatchthroughRequest>();
  readonly progressSet = output<ProgressUpdate>();
  readonly finished = output<string>();
  readonly abandoned = output<string>();
  readonly removed = output<string>();

  protected readonly problem = signal<string | null>(null);
  protected readonly running = computed(() => this.items().find((w) => w.status === 'IN_PROGRESS') ?? null);
  protected readonly earlier = computed(() => this.items().filter((w) => w.status !== 'IN_PROGRESS'));

  protected progress(w: Watchthrough): string {
    return formatProgress(w);
  }

  protected describe(w: Watchthrough): string {
    const dates = [w.startedOn, w.finishedOn].filter((d) => d !== undefined).join(' to ');
    return [w.status === 'FINISHED' ? 'Finished' : 'Abandoned', dates, this.progress(w)].filter((x) => x).join(' · ');
  }

  protected start(season: HTMLInputElement, episode: HTMLInputElement): void {
    const s = numberOf(season);
    const e = numberOf(episode);
    const problem = progressProblem(this.seasons(), s, e);
    this.problem.set(problem);
    if (!problem) {
      this.started.emit({ startedOn: localDate(), currentSeason: s ?? undefined, currentEpisode: e ?? undefined });
    }
  }

  protected update(id: string, season: HTMLInputElement, episode: HTMLInputElement): void {
    const s = numberOf(season);
    const e = numberOf(episode);
    const problem = progressProblem(this.seasons(), s, e);
    this.problem.set(problem);
    if (!problem) {
      this.progressSet.emit({ id, progress: { currentSeason: s, currentEpisode: e } });
    }
  }
}

/** The number in an input, or null when it is empty. */
function numberOf(input: HTMLInputElement): number | null {
  return input.value.trim() === '' ? null : Number(input.value);
}
