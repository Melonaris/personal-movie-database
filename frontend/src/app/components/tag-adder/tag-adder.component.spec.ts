import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Label } from '../../models/label.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { TagAdderComponent } from './tag-adder.component';

@Component({
  imports: [TagAdderComponent],
  template: `<app-tag-adder
    [tags]="tags()"
    [taken]="taken()"
    (opened)="openedCount.set(openedCount() + 1)"
    (added)="added.push($event)"
  />`,
})
class Host {
  readonly tags = signal<Label[]>([
    { id: 't1', name: 'Comedy' },
    { id: 't2', name: 'comfort' },
    { id: 't3', name: 'sitcom' },
    { id: 't4', name: 'crime' },
    { id: 't5', name: 'cozy mood' },
    { id: 't6', name: 'cult classic' },
    { id: 't7', name: 'drama' },
  ]);
  readonly taken = signal<Label[]>([{ id: 't4', name: 'crime' }]);
  readonly openedCount = signal(0);
  readonly added: string[] = [];
}

describe('TagAdderComponent', () => {
  let fixture: ComponentFixture<Host>;

  beforeEach(async () => {
    fixture = TestBed.createComponent(Host);
    // attached, so focus moves really happen
    document.body.appendChild(fixture.nativeElement);
    await fixture.whenStable();
  });

  afterEach(() => (fixture.nativeElement as HTMLElement).remove());

  const el = () => fixture.nativeElement as HTMLElement;
  const pill = () => el().querySelector('button.add-pill') as HTMLButtonElement | null;
  const input = () => el().querySelector('input[role=combobox]') as HTMLInputElement | null;
  const options = () => [...el().querySelectorAll('[role=option]')] as HTMLElement[];
  const texts = () => options().map((o) => o.querySelector('.name')?.textContent?.trim());

  async function open(): Promise<void> {
    pill()!.click();
    await fixture.whenStable();
  }

  async function type(text: string): Promise<void> {
    input()!.value = text;
    input()!.dispatchEvent(new Event('input'));
    await fixture.whenStable();
  }

  async function key(name: string): Promise<KeyboardEvent> {
    const event = new KeyboardEvent('keydown', { key: name, cancelable: true, bubbles: true });
    input()!.dispatchEvent(event);
    await fixture.whenStable();
    return event;
  }

  it('the dashed + Tag pill opens a focused combobox and says so', async () => {
    expect(pill()?.textContent).toContain('Tag');
    expect(input()).toBeNull();
    await open();
    expect(pill()).toBeNull();
    expect(document.activeElement).toBe(input());
    expect(input()?.getAttribute('aria-label')).toBe('Add a tag');
    expect(fixture.componentInstance.openedCount()).toBe(1);
  });

  it('with an empty input it offers the first 5 tags, leaving out those on the entry', async () => {
    await open();
    expect(texts()).toEqual(['Comedy', 'comfort', 'sitcom', 'cozy mood', 'cult classic']);
  });

  it('typing filters fuzzily, best first, marks the matched letters, and offers at most 5', async () => {
    await open();
    await type('com');
    expect(texts().slice(0, 3)).toEqual(['Comedy', 'comfort', 'cozy mood']);
    const marks = [...options()[0].querySelectorAll('mark')].map((m) => m.textContent);
    expect(marks).toEqual(['Com']);
    await type('c');
    expect(options().filter((o) => !o.classList.contains('new')).length).toBe(5);
    expect(texts().at(-1)).toBe('Add new tag "c"');
  });

  it('a tag on the entry is never offered, not even by its exact name, and is no new tag', async () => {
    await open();
    await type('crime');
    expect(texts()).not.toContain('crime');
    expect(texts().some((t) => t?.startsWith('Add new tag'))).toBe(false);
    await type('CRIME');
    expect(options().length).toBe(0);
    expect(input()?.getAttribute('aria-expanded')).toBe('false');
  });

  it('new text gets the last row "Add new tag"; an existing name (any case) does not', async () => {
    await open();
    await type('com');
    expect(texts().at(-1)).toBe('Add new tag "com"');
    await type('comedy');
    expect(texts()).toEqual(['Comedy']);
    await type('rainy day');
    expect(texts()).toEqual(['Add new tag "rainy day"']);
  });

  it('the arrow keys move the highlight (wrapping) and Enter adds it; the input stays open and empties', async () => {
    await open();
    await type('com');
    const n = options().length;
    expect(options()[0].getAttribute('aria-selected')).toBe('true');
    expect(input()?.getAttribute('aria-activedescendant')).toBe(options()[0].id);
    expect((await key('ArrowDown')).defaultPrevented).toBe(true);
    expect(input()?.getAttribute('aria-activedescendant')).toBe(options()[1].id);
    await key('ArrowUp');
    await key('ArrowUp');
    expect(options()[n - 1].getAttribute('aria-selected')).toBe('true');
    await key('Enter');
    expect(fixture.componentInstance.added).toEqual(['com']);
    expect(input()?.value).toBe('');
    expect(document.activeElement).toBe(input());

    await type('dra');
    await key('Enter');
    expect(fixture.componentInstance.added).toEqual(['com', 'drama']);
  });

  it('Enter with nothing matching creates the new tag (trimmed)', async () => {
    await open();
    await type('  rainy day ');
    await key('Enter');
    expect(fixture.componentInstance.added).toEqual(['rainy day']);
  });

  it('a click on a row adds it; pressing it keeps the focus in the input', async () => {
    await open();
    await type('sit');
    const row = options()[0];
    const press = new Event('pointerdown', { cancelable: true });
    row.dispatchEvent(press);
    expect(press.defaultPrevented).toBe(true);
    row.click();
    await fixture.whenStable();
    expect(fixture.componentInstance.added).toEqual(['sitcom']);
    expect(input()).not.toBeNull();
  });

  it('a tag added by the page drops out of the offer', async () => {
    await open();
    await type('com');
    fixture.componentInstance.taken.set([...fixture.componentInstance.taken(), { id: 't1', name: 'Comedy' }]);
    await fixture.whenStable();
    expect(texts()).not.toContain('Comedy');
  });

  it('Escape closes it and gives the focus back to the pill, without the event going further', async () => {
    await open();
    await type('com');
    const event = await key('Escape');
    expect(event.defaultPrevented).toBe(true);
    expect(input()).toBeNull();
    expect(document.activeElement).toBe(pill());
  });

  it('leaving the input closes it', async () => {
    await open();
    input()!.dispatchEvent(new FocusEvent('blur', { relatedTarget: null }));
    await fixture.whenStable();
    expect(input()).toBeNull();
    expect(pill()).not.toBeNull();
  });

  it('is a combobox with a listbox of options', async () => {
    await open();
    await type('c');
    const list = el().querySelector('[role=listbox]') as HTMLElement;
    expect(input()?.getAttribute('aria-controls')).toBe(list.id);
    expect(input()?.getAttribute('aria-expanded')).toBe('true');
    expect(options().every((o) => o.id.startsWith(list.id.replace('-list', '')))).toBe(true);
  });

  it.runIf(FULL_BUILD)('full mode marks a hidden tag in the offer', async () => {
    fixture.componentInstance.tags.set([{ id: 't9', name: 'secret', hidden: true } as Label]);
    await open();
    expect(el().querySelector('[data-name=secret] + app-item-badge .hidden-icon')).not.toBeNull();
  });

  it.runIf(!FULL_BUILD)('the normal build shows no hidden mark, whatever the data', async () => {
    fixture.componentInstance.tags.set([{ id: 't9', name: 'secret', hidden: true } as Label]);
    await open();
    expect(el().querySelector('.hidden-icon')).toBeNull();
    expect(el().textContent).not.toMatch(/hidden/i);
  });
});
