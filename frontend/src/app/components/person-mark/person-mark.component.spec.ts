import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FULL_BUILD } from '../../testing/build-variant';
import { PersonMarkComponent } from './person-mark.component';

@Component({
  imports: [PersonMarkComponent],
  template: `<app-person-mark [item]="item()" />`,
})
class Host {
  readonly item = signal<object | null>(null);
}

describe('PersonMarkComponent', () => {
  async function render(item: object | null): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.item.set(item);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  const mark = (el: HTMLElement) => el.querySelector('app-person-mark svg');

  it('renders nothing for normal-mode data and unmarked actors', async () => {
    for (const item of [
      null,
      { person: { id: '1', name: 'A' }, entryCount: 1 },
      { person: { id: '1', name: 'A', hidden: false }, entryCount: 1, hasHiddenEntries: false },
    ]) {
      expect((await render(item)).querySelector('app-person-mark')?.children.length).toBe(0);
    }
  });

  it.runIf(!FULL_BUILD)('the normal build renders nothing at all, even for full-mode data', async () => {
    const el = await render({ person: { id: '1', name: 'A', hidden: true }, entryCount: 1, hasHiddenEntries: true });
    expect(el.querySelector('app-person-mark')?.innerHTML).toBe('');
  });

  it.runIf(FULL_BUILD)('the full build: the amber eye for a hidden actor, with or without hidden entries', async () => {
    let el = await render({ person: { id: '1', name: 'A', hidden: true }, entryCount: 1, hasHiddenEntries: false });
    expect(mark(el)?.getAttribute('data-tone')).toBe('amber');
    expect(mark(el)?.getAttribute('aria-label')).toBe('Hidden');
    el = await render({ person: { id: '1', name: 'A', hidden: true }, entryCount: 2, hasHiddenEntries: true });
    expect(mark(el)?.getAttribute('data-tone')).toBe('amber');
    expect(mark(el)?.getAttribute('aria-label')).toBe('Hidden, has hidden entries');
    expect(el.querySelectorAll('app-person-mark svg').length).toBe(1);
  });

  it.runIf(FULL_BUILD)('the full build: the muted eye for an actor that only has hidden entries', async () => {
    const el = await render({ person: { id: '1', name: 'A', hidden: false }, entryCount: 3, hasHiddenEntries: true });
    expect(mark(el)?.getAttribute('data-tone')).toBe('muted');
    expect(mark(el)?.getAttribute('aria-label')).toBe('Has hidden entries');
  });
});
