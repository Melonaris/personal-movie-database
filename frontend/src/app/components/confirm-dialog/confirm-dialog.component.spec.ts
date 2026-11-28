import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialog, MatDialogRef } from '@angular/material/dialog';
import { Subject, firstValueFrom, of } from 'rxjs';
import { ConfirmDialogComponent, ConfirmDialogData, askConfirm } from './confirm-dialog.component';

const data: ConfirmDialogData = {
  title: 'Close without creating them?',
  message: 'Closing will not create these entries:',
  items: ['Thor', 'Dune'],
  answers: [
    { value: 'create', label: 'Create them', primary: true },
    { value: 'discard', label: 'Discard' },
    { value: 'keep', label: 'Keep adding' },
  ],
  safe: 'keep',
};

describe('ConfirmDialogComponent', () => {
  let fixture: ComponentFixture<ConfirmDialogComponent>;
  const close = vi.fn();
  let backdrop: Subject<MouseEvent>;
  let keys: Subject<KeyboardEvent>;
  const ref = { close, disableClose: false, backdropClick: () => backdrop, keydownEvents: () => keys };

  beforeEach(async () => {
    close.mockReset();
    backdrop = new Subject<MouseEvent>();
    keys = new Subject<KeyboardEvent>();
    TestBed.configureTestingModule({
      providers: [
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: MatDialogRef, useValue: ref },
      ],
    });
    fixture = TestBed.createComponent(ConfirmDialogComponent);
    await fixture.whenStable();
  });

  const el = () => fixture.nativeElement as HTMLElement;

  it('shows the title, the sentence, the list and the answers in order, the primary one filled', () => {
    expect(el().querySelector('.heading')?.textContent).toBe('Close without creating them?');
    expect(el().querySelector('.message')?.textContent).toBe('Closing will not create these entries:');
    expect([...el().querySelectorAll('.items li')].map((li) => li.textContent)).toEqual(['Thor', 'Dune']);
    const buttons = [...el().querySelectorAll<HTMLButtonElement>('button.answer')];
    expect(buttons.map((b) => b.textContent?.trim())).toEqual(['Create them', 'Discard', 'Keep adding']);
    expect(buttons[0].hasAttribute('mat-flat-button')).toBe(true);
  });

  it('answers with the clicked value', () => {
    el().querySelector<HTMLButtonElement>('[data-answer=discard]')!.click();
    expect(close).toHaveBeenCalledWith('discard');
  });

  it('answers the safe value on Escape and on a click beside it', () => {
    expect(ref.disableClose).toBe(true);
    keys.next(new KeyboardEvent('keydown', { key: 'Escape', cancelable: true }));
    backdrop.next(new MouseEvent('click'));
    expect(close.mock.calls).toEqual([['keep'], ['keep']]);
  });

  it('askConfirm opens it as an alert dialog and maps a close without value to the safe answer', async () => {
    const open = vi.fn().mockReturnValue({ afterClosed: () => of(undefined) });
    const answer = await firstValueFrom(askConfirm({ open } as unknown as MatDialog, data));
    expect(answer).toBe('keep');
    expect(open.mock.calls[0][1]).toMatchObject({ data, role: 'alertdialog', ariaLabel: data.title });
  });
});
