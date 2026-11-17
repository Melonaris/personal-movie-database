import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { HiddenIconComponent } from './hidden-icon.component';

@Component({
  imports: [HiddenIconComponent],
  template: `<app-hidden-icon [item]="item()" />`,
})
class Host {
  readonly item = signal<{ hidden?: boolean } | null>(null);
}

describe('HiddenIconComponent', () => {
  it('renders only for items with hidden: true', async () => {
    const fixture = TestBed.createComponent(Host);
    const el = fixture.nativeElement as HTMLElement;
    for (const item of [null, {}, { hidden: false }]) {
      fixture.componentInstance.item.set(item);
      await fixture.whenStable();
      expect(el.querySelector('.hidden-icon')).toBeNull();
    }
    fixture.componentInstance.item.set({ hidden: true });
    await fixture.whenStable();
    expect(el.querySelector('.hidden-icon')).not.toBeNull();
  });
});
