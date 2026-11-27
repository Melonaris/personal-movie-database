import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { SortSelectComponent } from './sort-select.component';

describe('SortSelectComponent', () => {
  let fixture: ComponentFixture<SortSelectComponent>;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [{ provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } }] });
    fixture = TestBed.createComponent(SortSelectComponent);
    fixture.componentRef.setInput('options', [
      { value: 'name', label: 'By name' },
      { value: 'entries', label: 'Most entries' },
    ]);
    fixture.componentRef.setInput('value', 'entries');
    fixture.detectChanges();
  });

  it('shows the chosen option', async () => {
    await fixture.whenStable();
    fixture.detectChanges();
    const text = fixture.nativeElement.querySelector('.sort-select .mat-mdc-select-value-text');
    expect(text?.textContent?.trim()).toBe('Most entries');
  });

  it('emits the picked value', () => {
    const seen: string[] = [];
    fixture.componentInstance.changed.subscribe((v) => seen.push(v));
    (fixture.nativeElement.querySelector('.sort-select') as HTMLElement).click();
    fixture.detectChanges();
    (document.querySelectorAll('mat-option')[0] as HTMLElement).click();
    expect(seen).toEqual(['name']);
  });
});
