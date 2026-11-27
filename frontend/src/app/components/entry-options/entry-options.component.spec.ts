import { ComponentFixture, TestBed } from '@angular/core/testing';
import { EntryRequest } from '../../models/entry.model';
import { FieldDef } from '../../models/field.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { FULL_FIELDS, NORMAL_FIELDS, fullEntry, normalEntry } from '../../testing/test-entries';
import { EntryOptionsComponent } from './entry-options.component';

describe('EntryOptionsComponent', () => {
  let fixture: ComponentFixture<EntryOptionsComponent>;
  let changes: EntryRequest[];

  async function render(fields: FieldDef[], source: object | null, creating = false) {
    fixture = TestBed.createComponent(EntryOptionsComponent);
    fixture.componentRef.setInput('fields', fields);
    fixture.componentRef.setInput('source', source);
    fixture.componentRef.setInput('creating', creating);
    changes = [];
    fixture.componentInstance.changed.subscribe((c) => changes.push(c));
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const request = (): EntryRequest => {
    const r: EntryRequest = { title: 'Heat' };
    fixture.componentInstance.addTo(r);
    return r;
  };
  const toggle = () => el().querySelector('.hide-toggle [role=switch]') as HTMLButtonElement | null;

  it('normal mode: renders nothing and adds nothing', async () => {
    await render(NORMAL_FIELDS, normalEntry('e1', 'Heat'));
    expect(el().innerHTML).not.toMatch(/hidden/i);
    expect(toggle()).toBeNull();
    expect(request()).toEqual({ title: 'Heat' });
    await render(NORMAL_FIELDS, null, true);
    expect(request()).toEqual({ title: 'Heat' });
  });

  it.runIf(!FULL_BUILD)('the normal build renders and adds nothing, even for full-mode data', async () => {
    await render(FULL_FIELDS, fullEntry('e1', 'Heat', true), true);
    expect(el().innerHTML).toBe('');
    expect(request()).toEqual({ title: 'Heat' });
  });

  it.runIf(FULL_BUILD)('full mode: an edit starts from the entry and adds hidden only when it changed', async () => {
    await render(FULL_FIELDS, fullEntry('e1', 'Heat', true));
    expect(toggle()?.getAttribute('aria-checked')).toBe('true');
    expect(request()).toEqual({ title: 'Heat' });
    toggle()!.click();
    await fixture.whenStable();
    expect(changes).toEqual([{ hidden: false }]);
    expect(request()).toEqual({ title: 'Heat', hidden: false });
    // a new source starts over
    fixture.componentRef.setInput('source', fullEntry('e1', 'Heat', true));
    await fixture.whenStable();
    expect(toggle()?.getAttribute('aria-checked')).toBe('true');
    expect(request()).toEqual({ title: 'Heat' });
  });

  it.runIf(FULL_BUILD)("full mode: the toggle is the app's own switch, named by its visible text (review R99)", async () => {
    await render(FULL_FIELDS, fullEntry('e1', 'Heat', false));
    expect(el().querySelector('mat-slide-toggle')).toBeNull();
    expect(el().querySelector('app-toggle-switch.hide-toggle')).not.toBeNull();
    expect(toggle()?.getAttribute('aria-label')).toBe('Hidden');
    expect(toggle()?.textContent?.trim()).toBe('Hidden');
    expect(toggle()?.getAttribute('aria-checked')).toBe('false');
  });

  it.runIf(FULL_BUILD)('full mode: a new entry always says whether it is hidden', async () => {
    await render(FULL_FIELDS, null, true);
    expect(toggle()?.getAttribute('aria-checked')).toBe('false');
    expect(request()).toEqual({ title: 'Heat', hidden: false });
    await render(FULL_FIELDS, { hidden: true }, true);
    expect(request()).toEqual({ title: 'Heat', hidden: true });
  });
});

describe('EntryOptionsComponent as a menu item (step 26)', () => {
  async function render(item: { label: string; checked: boolean; change: EntryRequest } | null) {
    const fixture = TestBed.createComponent(EntryOptionsComponent);
    fixture.componentRef.setInput('fields', FULL_FIELDS);
    fixture.componentRef.setInput('source', fullEntry('e1', 'Heat', true));
    fixture.componentRef.setInput('menuItem', item);
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  it.runIf(!FULL_BUILD)('the normal build draws nothing, even when given an item', async () => {
    const el = await render({ label: 'x', checked: true, change: {} as EntryRequest });
    expect(el.innerHTML).toBe('');
  });

  it.runIf(FULL_BUILD)('the full build draws the item (box and text) instead of the toggle', async () => {
    const el = await render({ label: 'Hidden', checked: true, change: { hidden: false } as EntryRequest });
    expect(el.querySelector('.hide-toggle')).toBeNull();
    expect(el.querySelector('.label')?.textContent).toBe('Hidden');
    expect(el.querySelector('.box.on svg')).not.toBeNull();
    const off = await render({ label: 'Hidden', checked: false, change: { hidden: true } as EntryRequest });
    expect(off.querySelector('.box.on')).toBeNull();
  });
});
