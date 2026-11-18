import { ChangeDetectionStrategy, Component, inject, OnInit, signal } from '@angular/core';
import { MatListModule } from '@angular/material/list';
import { RouterLink } from '@angular/router';
import { HiddenIconComponent } from '../../components/hidden-icon/hidden-icon.component';
import { ContinueWatchingItem } from '../../models/watch.model';
import { WatchService } from '../../services/watch.service';
import { failureMessage } from '../../utils/api-error';
import { formatProgress } from '../../utils/watch-format';

/** "Continue watching": the series with a watchthrough in progress and where each one stands. */
@Component({
  selector: 'app-continue-page',
  imports: [RouterLink, MatListModule, HiddenIconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './continue.page.html',
  styleUrl: './continue.page.scss',
})
export class ContinuePage implements OnInit {
  private readonly watch = inject(WatchService);

  readonly items = signal<ContinueWatchingItem[]>([]);
  readonly loaded = signal(false);
  readonly error = signal<string | null>(null);

  ngOnInit(): void {
    this.watch.continueWatching().subscribe({
      next: (items) => {
        this.items.set(items);
        this.loaded.set(true);
      },
      error: (err: unknown) => this.error.set(failureMessage(err, 'Could not load the list.')),
    });
  }

  protected progress(item: ContinueWatchingItem): string {
    return formatProgress(item.watchthrough);
  }
}
