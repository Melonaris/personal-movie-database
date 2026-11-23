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
  template: `<app-value-or-unknown
    [field]="field()"
    [(value)]="value"
    [disabled]="disabled()"
    [inline]="inline()"
    [taken]="taken()"
    [placeholder]="placeholder()"
    [emptyIsUnknown]="emptyIsUnknown()"
  />`,
})
class Host {
  readonly field = signal<FieldDef>(RELEASE_DATE);
  readonly value = signal<FieldValue>(MISSING);
  readonly disabled = signal(false);
  readonly inline = signal(false);
  readonly taken = signal(false);
  readonly placeholder = signal('');
  readonly emptyIsUnknown = signal(false);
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
    expect(control().getAttribute('placeholder')).toBe('Unknown');
    expect(checkbox()!.checked).toBe(true);
  });

  it('the Unknown tick is named with its field for screen readers (review R83)', async () => {
    await render(RELEASE_DATE, known('1998-05-01'));
    const label = checkbox()!.closest('label')!;
    expect(label.textContent?.replace(/\s+/g, ' ').trim()).toBe('Unknown Release date');
    expect(label.querySelector('.sr-only')?.textContent?.trim()).toBe('Release date');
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

  describe('plain inputs and the Check step (step 18.9)', () => {
    const slot = () => el().querySelector('.unknown-toggle') as HTMLElement;

    it('is a plain input with a visible label, no Material form field', async () => {
      await render(RATING);
      expect(el().querySelector('mat-form-field')).toBeNull();
      expect(control().classList).toContain('pmdb-input');
      const label = el().querySelector('label.field-label') as HTMLLabelElement;
      expect(label.textContent?.trim()).toBe('Rating');
      expect(label.htmlFor).toBe(control().id);
    });

    it('the description is a text area four lines high', async () => {
      await render(DESCRIPTION);
      expect(control().getAttribute('rows')).toBe('4');
    });

    it('inline: named by aria-label, and the Unknown slot is there even for a field that cannot be unknown', async () => {
      await render(TITLE, known('Heat'));
      host.inline.set(true);
      await fixture.whenStable();
      expect(el().querySelector('label.field-label')).toBeNull();
      expect(control().getAttribute('aria-label')).toBe('Title');
      expect(slot().classList).toContain('empty');
    });

    it('taken: the same input, flat and read-only, the Unknown tick kept invisible in its slot', async () => {
      await render(RELEASE_DATE, known('1995-12-15'));
      host.inline.set(true);
      host.taken.set(true);
      await fixture.whenStable();
      const before = control();
      const tick = slot();
      expect(before.classList).toContain('flat');
      expect((before as HTMLInputElement).readOnly).toBe(true);
      expect(before.getAttribute('type')).toBe('text');
      expect((before as HTMLInputElement).value).toBe('15 December 1995');
      expect(tick.classList).toContain('reserved');

      host.taken.set(false);
      await fixture.whenStable();
      expect(control()).toBe(before);
      expect(slot()).toBe(tick);
      expect(before.classList).not.toContain('flat');
      expect((before as HTMLInputElement).readOnly).toBe(false);
      expect(before.getAttribute('type')).toBe('date');
      expect((before as HTMLInputElement).value).toBe('1995-12-15');
      expect(tick.classList).not.toContain('reserved');
    });

    it('shows the placeholder in the empty input, and "Unknown" while unknown', async () => {
      await render(DESCRIPTION);
      host.placeholder.set('A crime saga.');
      await fixture.whenStable();
      expect(control().getAttribute('placeholder')).toBe('A crime saga.');
      expect(control().value).toBe('');
      await toggleUnknown();
      expect(control().getAttribute('placeholder')).toBe('Unknown');
    });

    it('empty is unknown (U8): the tick starts ticked, unticks on a number, ticks again when cleared', async () => {
      await render(RATING, UNKNOWN);
      host.emptyIsUnknown.set(true);
      await fixture.whenStable();
      expect(checkbox()!.checked).toBe(true);
      expect(control().disabled).toBe(false);
      expect(control().getAttribute('placeholder')).toBe('Unknown');
      await type('8');
      expect(host.value()).toEqual(known(8));
      expect(checkbox()!.checked).toBe(false);
      await type('');
      expect(host.value()).toEqual(UNKNOWN);
      expect(checkbox()!.checked).toBe(true);
    });
  });

  it('can be disabled as a whole', async () => {
    await render(RELEASE_DATE);
    host.disabled.set(true);
    await fixture.whenStable();
    expect(control().disabled).toBe(true);
    expect(checkbox()!.disabled).toBe(true);
  });
});
