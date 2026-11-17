import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FieldValue, MISSING, known } from '../fields/field.model';
import { TAGS } from '../fields/test-fields';
import { Label } from './entry.model';
import { LabelChipsComponent } from './label-chips.component';

@Component({
  imports: [LabelChipsComponent],
  template: `<app-label-chips [field]="field" [(value)]="value" [labels]="labels()" />`,
})
class Host {
  readonly field = TAGS;
  readonly value = signal<FieldValue>(MISSING);
  readonly labels = signal<Label[]>([]);
}

describe('LabelChipsComponent', () => {
  let fixture: ComponentFixture<Host>;
  let http: HttpTestingController;

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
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

  it('marks hidden labels only when the label says so (full mode)', async () => {
    fixture.componentInstance.value.set(known(['crime', 'secret']));
    fixture.componentInstance.labels.set([
      { id: '1', name: 'crime' },
      { id: '2', name: 'secret', hidden: true },
    ]);
    await fixture.whenStable();
    expect(el().querySelector('[data-name=secret] .hidden-icon')).not.toBeNull();
    expect(el().querySelector('[data-name=crime] .hidden-icon')).toBeNull();
  });

  it('asks the tag endpoint for suggestions', async () => {
    const input = el().querySelector('input') as HTMLInputElement;
    input.value = 'com';
    input.dispatchEvent(new Event('input'));
    const req = await vi.waitFor(() => http.expectOne((r) => r.url === '/api/tags'));
    expect(req.request.params.get('q')).toBe('com');
    req.flush([{ id: '1', name: 'comfort watch' }]);
    http.verify();
  });
});
