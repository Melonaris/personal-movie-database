import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { ChangelogVersion } from '../../models/changelog.model';
import { ChangelogService } from '../../services/changelog.service';
import { failureMessage } from '../../utils/api-error';
import { versionLabel } from '../../utils/app-info';

/** What is new in each version (the footer's version links here), from the server's changelog. */
@Component({
  selector: 'app-changelog-page',
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './changelog.page.html',
  styleUrl: './changelog.page.scss',
})
export class ChangelogPage {
  /** Null while loading. */
  readonly versions = signal<ChangelogVersion[] | null>(null);
  readonly error = signal<string | null>(null);
  protected readonly versionLabel = versionLabel;

  constructor() {
    inject(ChangelogService)
      .versions()
      .subscribe({
        next: (versions) => this.versions.set(versions),
        error: (err: unknown) => this.error.set(failureMessage(err, 'Could not load the changelog.')),
      });
  }
}
