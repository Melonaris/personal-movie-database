import { ComponentFixture, TestBed } from '@angular/core/testing';
import { EXTRAS_BUILD } from '../../testing/extras-variant';
import { ShellExtrasComponent } from './shell-extras.component';

describe('ShellExtrasComponent', () => {
  let fixture: ComponentFixture<ShellExtrasComponent>;

  async function render(loggedIn: boolean) {
    fixture = TestBed.createComponent(ShellExtrasComponent);
    fixture.componentRef.setInput('loggedIn', loggedIn);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;

  it('has the run output the shell listens to', async () => {
    await render(true);
    const emitted: string[] = [];
    fixture.componentInstance.run.subscribe((id) => emitted.push(id));
    fixture.componentInstance.run.emit('x');
    expect(emitted).toEqual(['x']);
  });

  it.runIf(!EXTRAS_BUILD)('the stand-in renders nothing at all, logged in or not', async () => {
    for (const loggedIn of [false, true]) {
      await render(loggedIn);
      expect(el().innerHTML.trim()).toBe('');
    }
  });
});
