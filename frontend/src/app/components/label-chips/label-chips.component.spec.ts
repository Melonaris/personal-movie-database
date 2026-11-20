import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FieldValue } from '../../models/field.model';
import { Label } from '../../models/label.model';
import { FULL_BUILD } from '../../testing/build-variant';
import { TAGS } from '../../testing/test-fields';
import { MISSING, known } from '../../utils/field-values';
import { LabelChipsComponent } from './label-chips.component';

@Component({
  imports: [LabelChipsComponent],
  template: `<app-label-chips
    [field]="field"
    [(value)]="value"
    [labels]="labels()"
    [suggestions]="suggestions()"
    (search)="searched.set($event)"
  />`,
})
class Host {
  readonly field = TAGS;
  readonly value = signal<FieldValue>(MISSING);
  readonly labels = signal<Label[]>([]);
  readonly suggestions = signal<Label[]>([]);
  readonly searched = signal<string | null>(null);
}

describe('LabelChipsComponent', () => {
  let fixture: ComponentFixture<Host>;

  beforeEach(async () => {
    fixture = TestBed.createComponent(Host);
    await fixture.whenStable();
  });

  const chips = () => fixture.debugElement.children[0].componentInstance as LabelChipsComponent;
  const el = () => fixture.nativeElement as HTMLElement;

  it('adds and removes names; empty is MISSING', async () => {
    chips().add(' comfort watch ');
    chips().add('rainy day');
    chips().add('rainy day');
    expect(fixture.componentInstance.value()).toEqual(known(['comfort watch', 'rainy day']));
    chips().remove('comfort watch');
    chips().remove('rainy day');
    expect(fixture.componentInstance.value()).toEqual(MISSING);
  });

  it.runIf(FULL_BUILD)('marks hidden labels only when the label says so (full mode)', async () => {
    fixture.componentInstance.value.set(known(['crime', 'secret']));
    fixture.componentInstance.labels.set([
      { id: '1', name: 'crime' },
      { id: '2', name: 'secret', hidden: true } as Label,
    ]);
    await fixture.whenStable();
    expect(el().querySelector('[data-name=secret] .hidden-icon')).not.toBeNull();
    expect(el().querySelector('[data-name=crime] .hidden-icon')).toBeNull();
  });

  it('emits the typed text for suggestions instead of calling the API itself', async () => {
    const input = el().querySelector('input') as HTMLInputElement;
    input.value = 'com';
    input.dispatchEvent(new Event('input'));
    await vi.waitFor(() => expect(fixture.componentInstance.searched()).toBe('com'));
  });
});
