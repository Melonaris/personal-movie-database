import { ComponentFixture, TestBed } from '@angular/core/testing';
import { PillStatus, StatusPillComponent } from './status-pill.component';

describe('StatusPillComponent', () => {
  let fixture: ComponentFixture<StatusPillComponent>;

  async function create(status: PillStatus) {
    fixture = TestBed.createComponent(StatusPillComponent);
    fixture.componentRef.setInput('status', status);
    await fixture.whenStable();
  }

  const el = () => fixture.nativeElement as HTMLElement;

  it.each([
    ['watchlist', 'Watchlist'],
    ['watching', 'Watching'],
    ['watched', 'Watched'],
  ] as const)('shows %s as the text "%s" and carries the status for its colours', async (status, text) => {
    await create(status);
    expect(el().textContent?.trim()).toBe(text);
    expect(el().dataset['status']).toBe(status);
  });

  it('follows a changed status', async () => {
    await create('watchlist');
    fixture.componentRef.setInput('status', 'watching');
    await fixture.whenStable();
    expect(el().textContent?.trim()).toBe('Watching');
    expect(el().dataset['status']).toBe('watching');
  });
});
