import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { GenreListItem } from '../../models/genre.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { GenreMarkComponent } from './genre-mark.component';

@Component({
  imports: [GenreMarkComponent],
  template: `<app-genre-mark [item]="item()" />`,
})
class Host {
  readonly item = signal<GenreListItem | null>(null);
}

/** A row as the server sends it (the full build's rows carry `hidden` on the genre). */
function row(hidden?: boolean): GenreListItem {
  const genre = hidden === undefined ? { id: '1', name: 'Drama' } : { id: '1', name: 'Drama', hidden };
  return { genre, entryCount: 2 } as GenreListItem;
}

describe('GenreMarkComponent', () => {
  async function render(item: GenreListItem | null): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.item.set(item);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it.runIf(!FULL_BUILD)('renders nothing, whatever the row', async () => {
    const el = await render(row(true));
    expect(el.querySelector('app-genre-mark')?.children.length).toBe(0);
    expect(el.querySelector('.shade')).toBeNull();
  });

  it.runIf(FULL_BUILD)('shades a hidden genre and says Hidden; a visible one has no mark', async () => {
    let el = await render(row(true));
    expect(el.querySelector('.shade')).not.toBeNull();
    expect(el.querySelector('.mark')?.textContent?.trim()).toBe('Hidden');
    el = await render(row(false));
    expect(el.querySelector('.shade')).toBeNull();
  });
});
