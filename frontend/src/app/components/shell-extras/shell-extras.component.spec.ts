import { ComponentFixture, TestBed } from '@angular/core/testing';
import { EXTRAS_BUILD } from '../../testing/extras-variant';
import { ShellExtrasComponent } from './shell-extras.component';

describe('ShellExtrasComponent', () => {
  let fixture: ComponentFixture<ShellExtrasComponent>;

  beforeEach(async () => {
    fixture = TestBed.createComponent(ShellExtrasComponent);
    await fixture.whenStable();
  });

  it('has the run output the shell listens to', () => {
    const emitted: string[] = [];
    fixture.componentInstance.run.subscribe((id) => emitted.push(id));
    fixture.componentInstance.run.emit('x');
    expect(emitted).toEqual(['x']);
  });

  it.runIf(!EXTRAS_BUILD)('the stand-in renders nothing at all', () => {
    expect((fixture.nativeElement as HTMLElement).innerHTML.trim()).toBe('');
  });
});
