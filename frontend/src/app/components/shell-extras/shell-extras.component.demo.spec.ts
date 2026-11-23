import { OverlayContainer } from '@angular/cdk/overlay';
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

  it('shows the Demo menu only when logged in', async () => {
    await render(false);
    expect(el().querySelector('.demo-menu-button')).toBeNull();
    await render(true);
    expect(el().querySelector('.demo-menu-button')).not.toBeNull();
  });

  it('the menu items emit reset, logout and expire', async () => {
    await render(true);
    const emitted: string[] = [];
    fixture.componentInstance.run.subscribe((id) => emitted.push(id));
    const overlay = TestBed.inject(OverlayContainer).getContainerElement();
    const items: [string, string, string][] = [
      ['.demo-reset', 'Reset data', 'reset'],
      ['.demo-logout', 'Log out', 'logout'],
      ['.demo-expire', 'Expire session', 'expire'],
    ];
    for (const [cls, text, id] of items) {
      (el().querySelector('.demo-menu-button') as HTMLButtonElement).click();
      await fixture.whenStable();
      const item = overlay.querySelector(cls) as HTMLButtonElement;
      expect(item.textContent).toContain(text);
      item.click();
      await fixture.whenStable();
      expect(emitted.at(-1)).toBe(id);
    }
    expect(emitted).toEqual(['reset', 'logout', 'expire']);
  });
});
