import { ComponentFixture, TestBed } from '@angular/core/testing';
import { EXTRAS_BUILD } from '../../testing/extras-variant';
import { LoginExtrasComponent } from './login-extras.component';

describe('LoginExtrasComponent', () => {
  let fixture: ComponentFixture<LoginExtrasComponent>;

  beforeEach(async () => {
    fixture = TestBed.createComponent(LoginExtrasComponent);
    await fixture.whenStable();
  });

  const el = () => fixture.nativeElement as HTMLElement;

  it('has the submitWith output the login page listens to', () => {
    const emitted: string[] = [];
    fixture.componentInstance.submitWith.subscribe((p) => emitted.push(p));
    fixture.componentInstance.submitWith.emit('pw');
    expect(emitted).toEqual(['pw']);
  });

  it.runIf(!EXTRAS_BUILD)('the stand-in renders nothing at all', () => {
    expect(el().innerHTML.trim()).toBe('');
  });
});
