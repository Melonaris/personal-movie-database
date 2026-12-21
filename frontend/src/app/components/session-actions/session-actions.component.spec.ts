import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FULL_BUILD } from '../../testing/build-variant';
import { SessionActionsComponent } from './session-actions.component';

describe('SessionActionsComponent', () => {
  let fixture: ComponentFixture<SessionActionsComponent>;

  beforeEach(async () => {
    fixture = TestBed.createComponent(SessionActionsComponent);
    await fixture.whenStable();
  });

  /** Every form of the component: its target, method and button. */
  const forms = () =>
    [...(fixture.nativeElement as HTMLElement).querySelectorAll('form')].map((f) => [
      f.getAttribute('method'),
      f.getAttribute('action'),
      f.querySelector<HTMLButtonElement>('button[type=submit]')?.textContent?.trim(),
    ]);

  it.runIf(!FULL_BUILD)('the normal build has Logout only', () => {
    expect(forms()).toEqual([['post', '/_sso/logout', 'Logout']]);
  });

  it.runIf(FULL_BUILD)('the full build has Leave full mode and Logout', () => {
    expect(forms()).toEqual([
      ['post', '/_sso/leave-full', 'Leave full mode'],
      ['post', '/_sso/logout', 'Logout'],
    ]);
  });
});
