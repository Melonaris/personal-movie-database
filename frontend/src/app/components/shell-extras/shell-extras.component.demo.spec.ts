import { ComponentFixture, TestBed } from '@angular/core/testing';
import { EXTRAS_BUILD } from '../../testing/extras-variant';
import { ShellExtrasComponent } from './shell-extras.component';

// The demo variant's cases (`ng test --configuration demo`); skipped in the normal and full variants.
describe.runIf(EXTRAS_BUILD)('ShellExtrasComponent (demo)', () => {
  let fixture: ComponentFixture<ShellExtrasComponent>;

  async function render(loggedIn: boolean) {
    fixture = TestBed.createComponent(ShellExtrasComponent);
    fixture.componentRef.setInput('loggedIn', loggedIn);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;

  it('always shows the Demo label, logged in or not', async () => {
    for (const loggedIn of [false, true]) {
      await render(loggedIn);
      expect(el().querySelector('.demo-label')?.textContent?.trim()).toBe('Demo');
    }
  });
});
