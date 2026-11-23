import { ComponentFixture, TestBed } from '@angular/core/testing';
import { EXTRAS_BUILD } from '../../testing/extras-variant';
import { LoginExtrasComponent } from './login-extras.component';

// The demo variant's cases (`ng test --configuration demo`); skipped in the normal and full variants.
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
});
