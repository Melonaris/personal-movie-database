import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Collection } from '../../models/collection.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { CollectionPickerComponent } from './collection-picker.component';

function col(id: string, name: string, parentIds: string[] = [], extra: object = {}): Collection {
  return { id, name, parentIds, topLevel: parentIds.length === 0, memberCount: 2, childCount: 0, entryCount: 2, ...extra };
}

const marvel = col('marvel', 'Marvel');
const favourites = col('fav', 'Favourites');
const phase1 = col('p1', 'Phase 1', ['marvel', 'fav']);
const phase2 = col('p2', 'Phase 2', ['marvel']);
const all = [marvel, favourites, phase1, phase2];

@Component({
  imports: [CollectionPickerComponent],
  template: `<app-collection-picker
    [collections]="collections()"
    [exclude]="exclude()"
    [taken]="taken()"
    [offerNew]="offerNew()"
    [(value)]="text"
    (picked)="picked.push($event.id)"
    (newRequested)="created.push($event)"
  />`,
})
class Host {
  readonly collections = signal<Collection[]>(all);
  readonly exclude = signal<string[]>([]);
  readonly taken = signal<string[]>([]);
  readonly offerNew = signal(false);
  readonly text = signal('');
  readonly picked: string[] = [];
  readonly created: string[] = [];
}

describe('CollectionPickerComponent', () => {
  let fixture: ComponentFixture<Host>;
  let host: Host;
  const el = () => fixture.nativeElement as HTMLElement;
  const input = () => el().querySelector('input') as HTMLInputElement;
  const options = () => [...el().querySelectorAll('[role=option]')] as HTMLElement[];

  beforeEach(async () => {
    fixture = TestBed.createComponent(Host);
    host = fixture.componentInstance;
    await fixture.whenStable();
  });

  async function type(text: string): Promise<void> {
    input().value = text;
    input().dispatchEvent(new Event('input'));
    await fixture.whenStable();
  }

  async function key(name: string): Promise<KeyboardEvent> {
    const event = new KeyboardEvent('keydown', { key: name, bubbles: true, cancelable: true });
    input().dispatchEvent(event);
    await fixture.whenStable();
    return event;
  }

  it('is a combobox that lists the collections by name when focused', async () => {
    expect(input().getAttribute('role')).toBe('combobox');
    expect(input().getAttribute('aria-expanded')).toBe('false');
    input().dispatchEvent(new Event('focus'));
    await fixture.whenStable();
    expect(input().getAttribute('aria-expanded')).toBe('true');
    expect(options().map((o) => o.querySelector('.name')?.getAttribute('data-name'))).toEqual([
      'Favourites',
      'Marvel',
      'Phase 1',
      'Phase 2',
    ]);
  });

  it('tells same-named collections apart with the parents and names them for screen readers', async () => {
    await type('phase 1');
    const option = options()[0];
    expect(option.querySelector('.in-line')?.textContent?.trim()).toBe('in Favourites, Marvel');
    expect(option.getAttribute('aria-label')).toBe('Phase 1, in Favourites and Marvel');
    expect(option.querySelector('mark')).not.toBeNull();
  });

  it('leaves out the excluded and the taken collections', async () => {
    host.exclude.set(['marvel']);
    host.taken.set(['p2']);
    await type('');
    input().dispatchEvent(new Event('focus'));
    await fixture.whenStable();
    expect(options().map((o) => o.getAttribute('aria-label'))).toEqual(['Favourites', 'Phase 1, in Favourites and Marvel']);
  });

  it('shows at most 8 rows', async () => {
    host.collections.set(Array.from({ length: 12 }, (_, i) => col(`c${i}`, `Collection ${i}`)));
    await type('coll');
    expect(options()).toHaveLength(8);
  });

  it('moves the highlight with the arrows (wrapping) and picks with Enter, then empties and stays open for the next', async () => {
    await type('phase');
    expect(options()[0].classList.contains('active')).toBe(true);
    await key('ArrowDown');
    expect(options()[1].classList.contains('active')).toBe(true);
    expect(input().getAttribute('aria-activedescendant')).toBe(options()[1].id);
    await key('ArrowDown');
    expect(options()[0].classList.contains('active')).toBe(true);
    await key('ArrowUp');
    expect(options()[1].classList.contains('active')).toBe(true);
    const enter = await key('Enter');
    expect(enter.defaultPrevented).toBe(true);
    expect(host.picked).toEqual(['p2']);
    expect(host.text()).toBe('');
    expect(input().value).toBe('');
  });

  it('picks with a click and never takes the focus off the input', async () => {
    await type('mar');
    const down = new Event('pointerdown', { cancelable: true, bubbles: true });
    options()[0].dispatchEvent(down);
    expect(down.defaultPrevented).toBe(true);
    options()[0].click();
    expect(host.picked).toEqual(['marvel']);
  });

  it('Escape closes the list and the next typing opens it again; a closed list takes no Enter', async () => {
    await type('mar');
    const escape = await key('Escape');
    expect(escape.defaultPrevented).toBe(true);
    expect(options()).toHaveLength(0);
    await key('Enter');
    expect(host.picked).toEqual([]);
    await type('marv');
    expect(options().length).toBeGreaterThan(0);
  });

  it('offers New collection only when asked and when no collection has the name', async () => {
    await type('Comfort');
    expect(options()).toHaveLength(0);
    host.offerNew.set(true);
    await fixture.whenStable();
    expect(options().map((o) => o.textContent?.trim())).toEqual(['create_new_folderNew collection "Comfort"']);
    await key('Enter');
    expect(host.created).toEqual(['Comfort']);
    expect(host.picked).toEqual([]);
    await type(' marvel ');
    expect(options().some((o) => o.classList.contains('new'))).toBe(false);
    await type('x'.repeat(101));
    expect(options().some((o) => o.classList.contains('new'))).toBe(false);
  });

  it.runIf(FULL_BUILD)('the full build marks a hidden collection in its row', async () => {
    host.collections.set([col('h', 'Late night', [], { hidden: true })]);
    await type('late');
    expect(options()[0].querySelector('svg')?.getAttribute('aria-label')).toBe('Hidden');
  });

  it.runIf(!FULL_BUILD)('the normal build draws no mark in a row', async () => {
    host.collections.set([col('h', 'Late night', [], { hidden: true })]);
    await type('late');
    expect(options()[0].querySelector('svg')).toBeNull();
  });
});
