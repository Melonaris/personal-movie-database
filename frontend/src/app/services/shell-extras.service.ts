import { Injectable } from '@angular/core';

/**
 * Runs what `components/shell-extras` emits, by id. This build has no such helpers, so there is nothing to run; another
 * build configuration replaces this stand-in (docs/architecture.md → "Frontend", the slots).
 */
@Injectable({ providedIn: 'root' })
export class ShellExtrasService {
  async run(_id: string): Promise<void> {
    // nothing to run
  }
}
