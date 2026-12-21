import { OverlayContainer } from '@angular/cdk/overlay';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { EXTRAS_BUILD } from '../../testing/extras-variant';
import { ShellExtrasComponent } from './shell-extras.component';

// The demo variant's cases (`ng test --configuration demo`); skipped in the normal and full variants.
describe.runIf(EXTRAS_BUILD)('ShellExtrasComponent (demo)', () => {
  let fixture: ComponentFixture<ShellExtrasComponent>;

  beforeEach(async () => {
    fixture = TestBed.createComponent(ShellExtrasComponent);
    await fixture.whenStable();
  });

  const el = () => fixture.nativeElement as HTMLElement;

  it('shows the Demo label and the Demo menu', () => {
    expect(el().querySelector('.demo-label')?.textContent?.trim()).toBe('Demo');
    expect(el().querySelector('.demo-menu-button')).not.toBeNull();
  });

  it('the menu items emit reset and expire', async () => {
    const emitted: string[] = [];
    fixture.componentInstance.run.subscribe((id) => emitted.push(id));
    const overlay = TestBed.inject(OverlayContainer).getContainerElement();
    const items: [string, string, string][] = [
      ['.demo-reset', 'Reset data', 'reset'],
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
    expect(emitted).toEqual(['reset', 'expire']);
  });
});
