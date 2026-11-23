import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FieldValue } from '../../models/field.model';
import { COMPOSER } from '../../testing/test-fields';
import { MISSING, known } from '../../utils/field-values';
import { ReferenceInputComponent } from './reference-input.component';

describe('ReferenceInputComponent', () => {
  let fixture: ComponentFixture<ReferenceInputComponent>;
  let values: FieldValue[];
  let searches: string[];

  async function render(value: FieldValue = MISSING) {
    fixture = TestBed.createComponent(ReferenceInputComponent);
    fixture.componentRef.setInput('field', COMPOSER);
    fixture.componentRef.setInput('value', value);
    values = [];
    searches = [];
    fixture.componentInstance.value.subscribe((v) => values.push(v));
    fixture.componentInstance.search.subscribe((q) => searches.push(q));
    fixture.detectChanges();
    await fixture.whenStable();
  }

  const input = () => (fixture.nativeElement as HTMLElement).querySelector('input.reference-text') as HTMLInputElement;

  function type(text: string) {
    input().value = text;
    input().dispatchEvent(new Event('input'));
  }

  it('shows the current name and labels the input with the field', async () => {
    await render(known('Howard Shore'));
    expect(input().value).toBe('Howard Shore');
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Composer');
  });

  it('a typed name is KNOWN, an emptied input is MISSING', async () => {
    await render(known('Howard Shore'));
    type('Hans Zimmer');
    expect(values.at(-1)).toEqual(known('Hans Zimmer'));
    type('   ');
    expect(values.at(-1)).toEqual(MISSING);
  });

  it('asks for suggestions while typing (debounced, trimmed)', async () => {
    await render();
    vi.useFakeTimers();
    try {
      type('ho');
      type(' how ');
      vi.advanceTimersByTime(200);
      expect(searches).toEqual(['how']);
    } finally {
      vi.useRealTimers();
    }
  });

  it('picking a suggestion sets its name', async () => {
    await render();
    fixture.componentRef.setInput('suggestions', [{ id: 'c1', name: 'Howard Shore' }]);
    fixture.detectChanges();
    fixture.componentInstance.set('Howard Shore');
    expect(values.at(-1)).toEqual(known('Howard Shore'));
  });
  it('taken: the name flat and read-only; off: the placeholder in the empty input (step 18.9)', async () => {
    await render(known('Elliot Goldenthal'));
    fixture.componentRef.setInput('inline', true);
    fixture.componentRef.setInput('taken', true);
    fixture.detectChanges();
    const before = input();
    expect(before.readOnly).toBe(true);
    expect(before.classList).toContain('flat');
    expect(before.getAttribute('aria-label')).toBe('Composer');
    fixture.componentRef.setInput('taken', false);
    fixture.componentRef.setInput('value', MISSING);
    fixture.componentRef.setInput('placeholder', 'Elliot Goldenthal');
    fixture.detectChanges();
    expect(input()).toBe(before);
    expect(before.readOnly).toBe(false);
    expect(before.value).toBe('');
    expect(before.placeholder).toBe('Elliot Goldenthal');
  });
});

