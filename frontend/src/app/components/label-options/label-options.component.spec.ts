import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FULL_BUILD } from '../../testing/build-variant';
import { LabelOptionsComponent } from './label-options.component';

describe('LabelOptionsComponent', () => {
  let fixture: ComponentFixture<LabelOptionsComponent>;
  let emitted: object[];

  async function render(label: object) {
    fixture = TestBed.createComponent(LabelOptionsComponent);
    fixture.componentRef.setInput('label', label);
    emitted = [];
    fixture.componentInstance.changed.subscribe((c) => emitted.push(c));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;

  it('renders nothing for a label of a normal response', async () => {
    await render({ id: 's1', name: 'A24' });
    expect(el().textContent?.trim()).toBe('');
    expect(el().querySelector('button, input')).toBeNull();
  });

  it.runIf(!FULL_BUILD)('the normal stand-in renders nothing whatever it gets', async () => {
    await render({ id: 's1', name: 'A24', hidden: true });
    expect(el().innerHTML.trim()).toBe('');
  });

  it.runIf(FULL_BUILD)('full build: a switch named by the label that starts from it and emits the change', async () => {
    await render({ id: 's1', name: 'A24', hidden: true });
    const toggle = el().querySelector('app-toggle-switch.hide-label [role=switch]') as HTMLButtonElement;
    expect(toggle.getAttribute('aria-checked')).toBe('true');
    expect(toggle.getAttribute('aria-label')).toBe('Hidden: A24');
    expect(toggle.textContent?.trim()).toBe('Hidden');
    toggle.click();
    expect(emitted).toEqual([{ hidden: false }]);
    toggle.click();
    expect(emitted).toEqual([{ hidden: false }, { hidden: true }]);
  });

  it.runIf(FULL_BUILD)('full build: a new label object resets the switch to what is saved', async () => {
    await render({ id: 's1', name: 'A24', hidden: false });
    const toggle = () => el().querySelector('.hide-label [role=switch]') as HTMLButtonElement;
    toggle().click();
    await fixture.whenStable();
    expect(toggle().getAttribute('aria-checked')).toBe('true');
    fixture.componentRef.setInput('label', { id: 's1', name: 'A24', hidden: false });
    await fixture.whenStable();
    expect(toggle().getAttribute('aria-checked')).toBe('false');
  });
});
