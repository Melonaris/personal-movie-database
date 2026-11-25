import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FULL_BUILD } from '../../testing/build-variant';
import { PersonMenuOption, PersonMenuOptionsComponent, personMenuOptions } from './person-menu-options.component';

@Component({
  imports: [PersonMenuOptionsComponent],
  template: `<app-person-menu-options [option]="option()" />`,
})
class Host {
  readonly option = signal<PersonMenuOption | null>(null);
}

describe('PersonMenuOptionsComponent', () => {
  it('lists nothing for normal-mode data', () => {
    expect(personMenuOptions({ id: '1', name: 'A' })).toEqual([]);
    expect(personMenuOptions(null)).toEqual([]);
  });

  it.runIf(!FULL_BUILD)('the normal build lists and renders nothing, even for full-mode data', async () => {
    expect(personMenuOptions({ id: '1', name: 'A', hidden: true })).toEqual([]);
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.option.set({ label: 'x', checked: true, change: {} });
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).querySelector('app-person-menu-options')?.innerHTML).toBe('');
  });

  it.runIf(FULL_BUILD)('the full build: the Hidden item saves the other value', async () => {
    expect(personMenuOptions({ id: '1', name: 'A', hidden: false })).toEqual([
      { label: 'Hidden', checked: false, change: { hidden: true } },
    ]);
    const [on] = personMenuOptions({ id: '1', name: 'A', hidden: true });
    expect(on).toEqual({ label: 'Hidden', checked: true, change: { hidden: false } });
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.option.set(on);
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('.label')?.textContent).toBe('Hidden');
    expect(el.querySelector('.box.on svg')).not.toBeNull();
  });
});
