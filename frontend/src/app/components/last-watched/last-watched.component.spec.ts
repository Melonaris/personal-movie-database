import { ComponentFixture, TestBed } from '@angular/core/testing';
import { LastWatchedComponent } from './last-watched.component';

describe('LastWatchedComponent', () => {
  let fixture: ComponentFixture<LastWatchedComponent>;
  const el = () => fixture.nativeElement as HTMLElement;
  const input = () => el().querySelector('input') as HTMLInputElement;

  beforeEach(async () => {
    fixture = TestBed.createComponent(LastWatchedComponent);
    fixture.detectChanges();
    await fixture.whenStable();
  });

  it('one labelled date input, 1 January 2000 by default', () => {
    expect([input().type, input().name, input().value]).toEqual(['date', 'lastWatchedOn', '2000-01-01']);
    expect(el().querySelector('label')?.textContent?.trim()).toBe('Last watched');
    expect(input().labels?.length).toBe(1);
    expect(input().classList.contains('pmdb-input')).toBe(true);
  });

  it('emits the text as typed and marks the input invalid on request', async () => {
    const dates: string[] = [];
    fixture.componentInstance.date.subscribe((d) => dates.push(d));
    input().value = '2024-03-01';
    input().dispatchEvent(new Event('input'));
    input().value = '';
    input().dispatchEvent(new Event('input'));
    expect(dates).toEqual(['2024-03-01', '']);
    fixture.componentRef.setInput('invalid', true);
    fixture.componentRef.setInput('describedBy', 'err');
    fixture.detectChanges();
    await fixture.whenStable();
    expect([input().getAttribute('aria-invalid'), input().getAttribute('aria-describedby')]).toEqual(['true', 'err']);
  });
});
