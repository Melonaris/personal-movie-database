import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FULL_BUILD } from '../../testing/build-variant';
import { ItemBadgeComponent } from './item-badge.component';

@Component({
  imports: [ItemBadgeComponent],
  template: `<app-item-badge [item]="item()" />`,
})
class Host {
  readonly item = signal<object | null>(null);
}

describe('ItemBadgeComponent', () => {
  async function render(item: object | null): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.item.set(item);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it('renders nothing for normal-mode data and unflagged items', async () => {
    for (const item of [null, {}, { id: '1', name: 'crime' }, { hidden: false }]) {
      expect((await render(item)).querySelector('app-item-badge')?.children.length).toBe(0);
    }
  });

  it.runIf(!FULL_BUILD)('the normal build renders nothing at all, even for a flagged item', async () => {
    expect((await render({ hidden: true })).querySelector('app-item-badge')?.innerHTML).toBe('');
  });

  it.runIf(FULL_BUILD)('the full build marks items with hidden: true', async () => {
    const el = await render({ hidden: true });
    expect(el.querySelector('.hidden-icon')?.getAttribute('aria-label')).toBe('Hidden');
  });
});
