import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { TagListItem } from '../../models/tag.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { TagMarkComponent } from './tag-mark.component';

@Component({
  imports: [TagMarkComponent],
  template: `<app-tag-mark [item]="item()" />`,
})
class Host {
  readonly item = signal<TagListItem | null>(null);
}

/** A row as the server sends it (the full build's rows carry `hidden` on the tag). */
function row(hidden?: boolean): TagListItem {
  const tag = hidden === undefined ? { id: '1', name: 'Drama' } : { id: '1', name: 'Drama', hidden };
  return { tag, entryCount: 2 } as TagListItem;
}

describe('TagMarkComponent', () => {
  async function render(item: TagListItem | null): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.item.set(item);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it.runIf(!FULL_BUILD)('renders nothing, whatever the row', async () => {
    const el = await render(row(true));
    expect(el.querySelector('app-tag-mark')?.children.length).toBe(0);
    expect(el.querySelector('.shade')).toBeNull();
  });

  it.runIf(FULL_BUILD)('shades a hidden tag and says Hidden; a visible one has no mark', async () => {
    let el = await render(row(true));
    expect(el.querySelector('.shade')).not.toBeNull();
    expect(el.querySelector('.mark')?.textContent?.trim()).toBe('Hidden');
    el = await render(row(false));
    expect(el.querySelector('.shade')).toBeNull();
  });
});
