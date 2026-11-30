import { Component, inject } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, RouteReuseStrategy, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { AppRouteReuseStrategy, REMOUNT_ON_PARAM_CHANGE } from './app.route-reuse';

/** A page that counts its instances and keeps the id it was made with. */
let made = 0;
@Component({ template: '' })
class IdPage {
  readonly id = inject(ActivatedRoute).snapshot.paramMap.get('id');
  constructor() {
    made++;
  }
}

describe('AppRouteReuseStrategy (step 33)', () => {
  let harness: RouterTestingHarness;

  beforeEach(() => {
    made = 0;
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'entries/:id', component: IdPage, data: { [REMOUNT_ON_PARAM_CHANGE]: true } },
          { path: 'people/:id', component: IdPage },
        ]),
        { provide: RouteReuseStrategy, useClass: AppRouteReuseStrategy },
      ],
    });
  });

  it('makes a flagged page afresh for other parameters, keeps it for the same ones and for a query change', async () => {
    harness = await RouterTestingHarness.create();
    const a = await harness.navigateByUrl('/entries/a', IdPage);
    const b = await harness.navigateByUrl('/entries/b', IdPage);
    expect(made).toBe(2);
    expect(a.id).toBe('a');
    expect(b.id).toBe('b');
    expect(await harness.navigateByUrl('/entries/b?tab=cast', IdPage)).toBe(b);
    expect(made).toBe(2);
  });

  it("keeps Angular's default for other routes: the page is reused when only the parameters change", async () => {
    harness = await RouterTestingHarness.create();
    const a = await harness.navigateByUrl('/people/a', IdPage);
    expect(await harness.navigateByUrl('/people/b', IdPage)).toBe(a);
    expect(made).toBe(1);
  });
});
