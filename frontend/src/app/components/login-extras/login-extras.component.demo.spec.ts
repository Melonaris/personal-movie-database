import { ComponentFixture, TestBed } from '@angular/core/testing';
import { EXTRAS_BUILD } from '../../testing/extras-variant';
import { LoginExtrasComponent } from './login-extras.component';

// The demo variant's cases (`ng test --configuration demo`); skipped in the normal and full variants. That the
// constants match docker/demo.env is checked in scripts/check-scripts.test.mjs.
describe.runIf(EXTRAS_BUILD)('LoginExtrasComponent (demo)', () => {
  let fixture: ComponentFixture<LoginExtrasComponent>;

  beforeEach(async () => {
    fixture = TestBed.createComponent(LoginExtrasComponent);
    await fixture.whenStable();
  });

  const el = () => fixture.nativeElement as HTMLElement;

  it('shows the Demo label', () => {
    expect(el().querySelector('.demo-label')?.textContent?.trim()).toBe('Demo');
  });

  it('has the three buttons in a row, in order', () => {
    const buttons = [...el().querySelectorAll('.demo-buttons button')].map((b) => b.textContent?.trim());
    expect(buttons).toEqual(['Normal', 'Full (hidden)', 'Unauthenticated']);
  });

  it('each button emits its password through submitWith', () => {
    const emitted: string[] = [];
    fixture.componentInstance.submitWith.subscribe((p) => emitted.push(p));
    for (const cls of ['.demo-normal', '.demo-full', '.demo-wrong']) {
      (el().querySelector(cls) as HTMLButtonElement).click();
    }
    expect(emitted).toEqual(['demo-normal', 'demo-full', 'wrong-password']);
  });

  it('shows the demo credentials as text', () => {
    const box = el().querySelector('.demo-credentials')?.textContent ?? '';
    expect(box).toContain('Demo credentials');
    for (const value of ['demo-normal', 'demo-full', 'wrong-password', 'pmdb_demo']) expect(box).toContain(value);
    expect(box.match(/pmdb_demo/g)).toHaveLength(3);
  });
});
