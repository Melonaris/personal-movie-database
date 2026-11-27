import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TabItem, TabStripComponent, tabId, tabPanelId } from './tab-strip.component';

@Component({
  imports: [TabStripComponent],
  template: `<app-tab-strip
    label="Sections"
    idPrefix="x"
    [tabs]="tabs()"
    [selected]="selected()"
    (selectedChange)="picked.push($event); selected.set($event)"
  />`,
})
class Host {
  readonly tabs = signal<TabItem[]>([
    { id: 'overview', label: 'Overview', marker: 'needs input' },
    { id: 'cast', label: 'Cast', count: 12 },
    { id: 'watching', label: 'Watching' },
  ]);
  readonly selected = signal('overview');
  readonly picked: string[] = [];
}

describe('TabStripComponent', () => {
  let fixture: ComponentFixture<Host>;

  beforeEach(async () => {
    fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
  });

  const el = () => fixture.nativeElement as HTMLElement;
  const tabs = () => [...el().querySelectorAll<HTMLButtonElement>('[role=tab]')];
  const tab = (id: string) => el().querySelector(`[data-tab=${id}]`) as HTMLButtonElement;
  async function key(name: string): Promise<KeyboardEvent> {
    const event = new KeyboardEvent('keydown', { key: name, bubbles: true, cancelable: true });
    (document.activeElement ?? tab('overview')).dispatchEvent(event);
    await fixture.whenStable();
    return event;
  }

  it('is a named tablist; only the selected tab is selected, in the tab order and names its panel', () => {
    const list = el().querySelector('[role=tablist]') as HTMLElement;
    expect(list.getAttribute('aria-label')).toBe('Sections');
    expect(tabs().map((t) => t.getAttribute('aria-selected'))).toEqual(['true', 'false', 'false']);
    expect(tabs().map((t) => t.getAttribute('tabindex'))).toEqual(['0', '-1', '-1']);
    expect(tab('overview').id).toBe(tabId('x', 'overview'));
    expect(tab('overview').getAttribute('aria-controls')).toBe(tabPanelId('x', 'overview'));
    expect(tab('cast').getAttribute('aria-controls')).toBeNull();
    expect(tab('overview').classList).toContain('active');
    expect(tabId('x', 'cast')).toBe('x-tab-cast');
    expect(tabPanelId('x', 'cast')).toBe('x-panel-cast');
  });

  it('shows a count after the label and a marker dot with its spoken text', () => {
    expect(tab('cast').querySelector('.count')?.textContent).toBe('12');
    expect(tab('overview').querySelector('.count')).toBeNull();
    expect(tab('overview').querySelector('.marker')?.getAttribute('aria-hidden')).toBe('true');
    expect(tab('overview').querySelector('.sr-only')?.textContent).toBe('(needs input)');
    expect(tab('cast').querySelector('.marker')).toBeNull();
    expect(tab('watching').textContent?.trim()).toBe('Watching');
  });

  it('a click selects a tab; clicking the selected one emits nothing', async () => {
    tab('cast').click();
    await fixture.whenStable();
    expect(fixture.componentInstance.picked).toEqual(['cast']);
    expect(tab('cast').getAttribute('aria-selected')).toBe('true');
    tab('cast').click();
    expect(fixture.componentInstance.picked).toEqual(['cast']);
  });

  it('arrow keys select and focus the next or previous tab, wrapping; Home and End the first and last', async () => {
    tab('overview').focus();
    expect((await key('ArrowRight')).defaultPrevented).toBe(true);
    expect(document.activeElement).toBe(tab('cast'));
    await key('ArrowRight');
    await key('ArrowRight'); // wraps to the first
    expect(document.activeElement).toBe(tab('overview'));
    await key('ArrowLeft'); // wraps to the last
    expect(document.activeElement).toBe(tab('watching'));
    await key('Home');
    expect(document.activeElement).toBe(tab('overview'));
    await key('End');
    expect(fixture.componentInstance.picked).toEqual(['cast', 'watching', 'overview', 'watching', 'overview', 'watching']);
    expect(tab('watching').getAttribute('aria-selected')).toBe('true');
    expect(tab('watching').getAttribute('tabindex')).toBe('0');
  });

  it('other keys are left alone', async () => {
    tab('overview').focus();
    expect((await key('Enter')).defaultPrevented).toBe(false);
    expect(fixture.componentInstance.picked).toEqual([]);
  });
});
