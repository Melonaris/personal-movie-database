import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { CompanyListItem } from '../../models/company.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { CompanyMarkComponent } from './company-mark.component';

@Component({
  imports: [CompanyMarkComponent],
  template: `<app-company-mark [item]="item()" />`,
})
class Host {
  readonly item = signal<CompanyListItem | null>(null);
}

/** A row as the server sends it (the full build's rows carry `hidden` on the label). */
function row(hidden?: boolean): CompanyListItem {
  const label = hidden === undefined ? { id: '1', name: 'A24' } : { id: '1', name: 'A24', hidden };
  return { label, entryCount: 2 } as CompanyListItem;
}

describe('CompanyMarkComponent', () => {
  async function render(item: CompanyListItem | null): Promise<HTMLElement> {
    const fixture = TestBed.createComponent(Host);
    fixture.componentInstance.item.set(item);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it.runIf(!FULL_BUILD)('renders nothing, whatever the row', async () => {
    const el = await render(row(true));
    expect(el.querySelector('app-company-mark')?.children.length).toBe(0);
    expect(el.querySelector('.shade')).toBeNull();
  });

  it.runIf(FULL_BUILD)('shades a hidden studio and says Hidden; a visible one has no mark', async () => {
    let el = await render(row(true));
    expect(el.querySelector('.shade')).not.toBeNull();
    expect(el.querySelector('.mark')?.textContent?.trim()).toBe('Hidden');
    el = await render(row(false));
    expect(el.querySelector('.shade')).toBeNull();
  });
});
