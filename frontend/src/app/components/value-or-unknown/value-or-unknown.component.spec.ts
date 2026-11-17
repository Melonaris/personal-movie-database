import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FieldDef, FieldValue } from '../../models/field.model';
import { MISSING, UNKNOWN, known } from '../../utils/field-values';
import {
  DESCRIPTION,
  FAVORITE,
  LAST_WATCHED,
  RATING,
  RELEASE_DATE,
  RUNTIME,
  STATUS,
  TAGS,
  TITLE,
} from '../../testing/test-fields';
import { ValueOrUnknownComponent } from './value-or-unknown.component';

@Component({
  imports: [ValueOrUnknownComponent],
  template: `<app-value-or-unknown [field]="field()" [(value)]="value" [disabled]="disabled()" />`,
})
class Host {
  readonly field = signal<FieldDef>(RELEASE_DATE);
  readonly value = signal<FieldValue>(MISSING);
  readonly disabled = signal(false);
}

describe('ValueOrUnknownComponent', () => {
  let fixture: ComponentFixture<Host>;
  let host: Host;

  async function render(field: FieldDef, value: FieldValue = MISSING) {
    fixture = TestBed.createComponent(Host);
    host = fixture.componentInstance;
    host.field.set(field);
    host.value.set(value);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;
  const control = () =>
    el().querySelector('input:not([type=checkbox]), textarea, select') as
      | HTMLInputElement
      | HTMLTextAreaElement
      | HTMLSelectElement;
  const checkbox = () => el().querySelector('.unknown-toggle input[type=checkbox]') as HTMLInputElement | null;
  const error = () => el().querySelector('.field-error')?.textContent?.trim() ?? null;

  async function type(text: string) {
    const c = control();
    c.value = text;
    c.dispatchEvent(new Event(c instanceof HTMLSelectElement ? 'change' : 'input'));
    await fixture.whenStable();
  }

  async function toggleUnknown() {
    checkbox()!.click();
    await fixture.whenStable();
  }

  it('renders the typed input for each widget', async () => {
    await render(RELEASE_DATE);
    expect(control().getAttribute('type')).toBe('date');
    await render(RATING);
    expect(control().getAttribute('type')).toBe('number');
    expect(control().getAttribute('min')).toBe('1');
    expect(control().getAttribute('max')).toBe('10');
    await render(RUNTIME);
    expect(control().getAttribute('type')).toBe('number');
    expect(el().textContent).toContain('min');
    await render(DESCRIPTION);
    expect(control().tagName).toBe('TEXTAREA');
    await render(STATUS);
    expect(control().tagName).toBe('SELECT');
    expect([...(control() as HTMLSelectElement).options].map((o) => o.textContent?.trim())).toEqual([
      '',
      'Want to watch',
      'Watched',
    ]);
    expect(el().textContent).toContain('Status');
  });

  it('typing a value gives KNOWN with the typed value', async () => {
    await render(RELEASE_DATE);
    await type('1998-05-01');
    expect(host.value()).toEqual(known('1998-05-01'));

    await render(RATING);
    await type('7');
    expect(host.value()).toEqual(known(7));
  });

  it('emptying the input gives MISSING', async () => {
    await render(DESCRIPTION, known('A heist.'));
    expect(control().value).toBe('A heist.');
    await type('');
    expect(host.value()).toEqual(MISSING);
  });

  it('ticking unknown gives UNKNOWN, disables the input and shows the unknown display', async () => {
    await render(RELEASE_DATE, known('1998-05-01'));
    expect(checkbox()!.checked).toBe(false);
    await toggleUnknown();
    expect(host.value()).toEqual(UNKNOWN);
    expect(control().disabled).toBe(true);
    expect(control().value).toBe('');
    expect(control().getAttribute('placeholder')).toBe('–');
    expect(checkbox()!.checked).toBe(true);
  });

  it('unticking unknown gives MISSING and enables the input again', async () => {
    await render(RELEASE_DATE, UNKNOWN);
    expect(control().disabled).toBe(true);
    await toggleUnknown();
    expect(host.value()).toEqual(MISSING);
    expect(control().disabled).toBe(false);
  });

  it('shows "needs input" for a missing field that needs input', async () => {
    await render(RELEASE_DATE, MISSING);
    expect(el().querySelector('.needs-input')?.textContent).toContain('needs input');
    await type('1998-05-01');
    expect(el().querySelector('.needs-input')).toBeNull();
  });

  it('gives instant feedback from the field rules', async () => {
    await render(RATING);
    await type('11');
    expect(error()).toBe('Rating must be at most 10');
    await type('0');
    expect(error()).toBe('Rating must be at least 1');
    await type('7.5');
    expect(error()).toBe('Rating must be a whole number');
    await type('8');
    expect(error()).toBeNull();
  });

  it('a required field has no unknown checkbox and must have a value', async () => {
    await render(TITLE, MISSING);
    expect(checkbox()).toBeNull();
    expect(error()).toBe('Title is required');
    await type('Heat');
    expect(host.value()).toEqual(known('Heat'));
    expect(error()).toBeNull();
  });

  it('selects an enum value', async () => {
    await render(STATUS, known('WANT_TO_WATCH'));
    expect((control() as HTMLSelectElement).value).toBe('WANT_TO_WATCH');
    await type('WATCHED');
    expect(host.value()).toEqual(known('WATCHED'));
    await type('');
    expect(host.value()).toEqual(MISSING);
  });

  it('distinguishes yes, no and empty for booleans', async () => {
    await render(FAVORITE);
    await type('false');
    expect(host.value()).toEqual(known(false));
    await type('true');
    expect(host.value()).toEqual(known(true));
    await type('');
    expect(host.value()).toEqual(MISSING);
  });

  it('takes tags as a comma-separated list, without an unknown checkbox', async () => {
    await render(TAGS);
    expect(checkbox()).toBeNull();
    await type('comfort watch, rainy day');
    expect(host.value()).toEqual(known(['comfort watch', 'rainy day']));
  });

  it('shows computed fields read-only', async () => {
    await render(LAST_WATCHED, known('2024-01-02'));
    expect(control()).toBeNull();
    expect(el().querySelector('.readonly')?.textContent).toContain('Last watched');
    expect(el().querySelector('.readonly-value')?.textContent).toBe('2024-01-02');
  });

  it('can be disabled as a whole', async () => {
    await render(RELEASE_DATE);
    host.disabled.set(true);
    await fixture.whenStable();
    expect(control().disabled).toBe(true);
    expect(checkbox()!.disabled).toBe(true);
  });
});
