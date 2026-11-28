import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { CollectionCoverComponent } from './collection-cover.component';

@Component({
  imports: [CollectionCoverComponent],
  template: `<app-collection-cover [posterPaths]="paths()" name="Marvel" />`,
})
class Host {
  readonly paths = signal<string[] | undefined>([]);
}

describe('CollectionCoverComponent', () => {
  async function render(paths: string[] | undefined): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.paths.set(paths);
    await fixture.whenStable();
    return (fixture.nativeElement as HTMLElement).querySelector('app-collection-cover') as HTMLElement;
  }

  it('shows the placeholder from the name without a poster', async () => {
    for (const paths of [[], undefined]) {
      const el = await render(paths);
      expect(el.querySelectorAll('app-poster')).toHaveLength(1);
      expect(el.getAttribute('data-count')).toBe('1');
      expect(el.textContent).toContain('M');
    }
  });

  it('is one tile per poster up to four and decorative', async () => {
    for (const n of [1, 2, 3, 4]) {
      const el = await render(Array.from({ length: n }, (_, i) => `/p${i}.jpg`));
      expect(el.querySelectorAll('app-poster')).toHaveLength(n);
      expect(el.getAttribute('data-count')).toBe(String(n));
      expect(el.getAttribute('aria-hidden')).toBe('true');
    }
    const el = await render(['/1.jpg', '/2.jpg', '/3.jpg', '/4.jpg', '/5.jpg']);
    expect(el.querySelectorAll('app-poster')).toHaveLength(4);
  });
});
