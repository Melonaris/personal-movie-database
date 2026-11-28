import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { BreadcrumbItem, BreadcrumbComponent } from './breadcrumb.component';

@Component({
  imports: [BreadcrumbComponent],
  template: `<app-breadcrumb [items]="items()" />`,
})
class Host {
  readonly items = signal<BreadcrumbItem[]>([]);
}

describe('BreadcrumbComponent', () => {
  let fixture: ReturnType<typeof TestBed.createComponent<Host>>;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [Host], providers: [provideRouter([])] });
    fixture = TestBed.createComponent(Host);
  });

  async function render(items: BreadcrumbItem[]): Promise<HTMLElement> {
    fixture.componentInstance.items.set(items);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it('renders the items in an accessible nav, in order, with the earlier ones as links', async () => {
    const el = await render([{ label: 'Library', link: '/' }, { label: 'Heat' }]);
    const nav = el.querySelector('nav')!;
    expect(nav.getAttribute('aria-label')).toBe('Breadcrumb');
    const items = Array.from(nav.querySelectorAll('li'));
    expect(items.map((li) => li.textContent?.replace('/', '').trim())).toEqual(['Library', 'Heat']);
    expect(items[0].querySelector('a')?.getAttribute('href')).toBe('/');
  });

  it('the last item is the current page: not a link, marked aria-current="page"', async () => {
    const el = await render([{ label: 'Library', link: '/' }, { label: 'Heat' }]);
    expect(el.querySelectorAll('a').length).toBe(1);
    const current = el.querySelector('[aria-current]') as HTMLElement;
    expect(current.getAttribute('aria-current')).toBe('page');
    expect(current.textContent).toBe('Heat');
    expect(current.closest('a')).toBeNull();
  });

  it('an item without a link is shown as text, and the separators are hidden from assistive tech', async () => {
    const el = await render([{ label: 'Actors', link: '/people' }, { label: 'Middle' }, { label: 'Last' }]);
    expect(el.querySelectorAll('a').length).toBe(1);
    expect(el.querySelector('[aria-current]')?.textContent).toBe('Last');
    expect(Array.from(el.querySelectorAll('.separator')).every((s) => s.getAttribute('aria-hidden') === 'true')).toBe(true);
  });
});
