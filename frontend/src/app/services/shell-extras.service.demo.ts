import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { PageLoadService } from './page-load.service';

/**
 * Demo build only (plan.md → Feature 10): the Demo menu's helpers, by the id the menu emits. The one demo service, so
 * the architecture check allows `HttpClient` in `services/*.service.demo.ts`. The demo endpoints are in the demo
 * backend only (`/api/demo/**`).
 */
@Injectable({ providedIn: 'root' })
export class ShellExtrasService {
  private readonly http = inject(HttpClient);
  private readonly pageLoad = inject(PageLoadService);

  async run(id: string): Promise<void> {
    switch (id) {
      case 'reset':
        await firstValueFrom(this.http.post('/api/demo/reset', null));
        this.pageLoad.reload();
        return;
      case 'expire':
        await firstValueFrom(this.http.post('/api/demo/session/expire', null));
        this.pageLoad.reload();
        return;
      default:
        throw new Error(`Unknown demo helper: ${id}`);
    }
  }
}
