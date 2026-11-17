import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { FieldDef, FieldValue, MISSING } from './field.model';
import { RELEASE_DATE } from './test-fields';
import { ValueOrUnknownComponent } from './value-or-unknown.component';

@Component({
  imports: [ValueOrUnknownComponent],
  template: `<app-value-or-unknown [field]="field()" [(value)]="value" />`,
})
class Host {
  readonly field = signal<FieldDef>(RELEASE_DATE);
  readonly value = signal<FieldValue>(MISSING);
}

describe('ValueOrUnknownComponent', () => {
  it('renders a date input with an unknown checkbox', async () => {
    const fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('input[type=date]')).toBeTruthy();
    expect(el.querySelector('mat-checkbox')).toBeTruthy();
  });
});
