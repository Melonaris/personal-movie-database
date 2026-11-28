import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { CoverEntry } from '../../models/collection.model';
import { CollectionCoverComponent } from './collection-cover.component';

@Component({
  imports: [CollectionCoverComponent],
  template: `<app-collection-cover [cover]="cover()" name="Marvel" />`,
})
class Host {
  readonly cover = signal<CoverEntry[] | undefined>([]);
}

describe('CollectionCoverComponent', () => {
  async function render(cover: CoverEntry[] | undefined): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.cover.set(cover);
    await fixture.whenStable();
    return (fixture.nativeElement as HTMLElement).querySelector('app-collection-cover') as HTMLElement;
  }

  it('shows the placeholder from the name without any entry', async () => {
    for (const cover of [[], undefined]) {
      const el = await render(cover);
      expect(el.querySelectorAll('app-poster')).toHaveLength(1);
      expect(el.getAttribute('data-count')).toBe('1');
      expect(el.textContent).toContain('M');
    }
  });

  it('is one tile per entry up to four and decorative', async () => {
    for (const n of [1, 2, 3, 4]) {
      const el = await render(Array.from({ length: n }, (_, i) => ({ title: `T${i}`, posterPath: `/p${i}.jpg` })));
      expect(el.querySelectorAll('app-poster')).toHaveLength(n);
      expect(el.getAttribute('data-count')).toBe(String(n));
      expect(el.getAttribute('aria-hidden')).toBe('true');
    }
    const five = Array.from({ length: 5 }, (_, i) => ({ title: `T${i}`, posterPath: `/p${i}.jpg` }));
    expect((await render(five)).querySelectorAll('app-poster')).toHaveLength(4);
  });

  it('step 28.17: an entry without a poster shows its own placeholder, not the collection\'s', async () => {
    const el = await render([{ title: 'Alien' }, { title: 'Dune', posterPath: '/d.jpg' }]);
    expect(el.querySelectorAll('app-poster')).toHaveLength(2);
    const first = el.querySelector('app-poster') as HTMLElement;
    expect(first.textContent).toContain('A');
    expect(first.textContent).not.toContain('M');
  });
});
