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
