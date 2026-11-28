import { MatDialogRef } from '@angular/material/dialog';
import { Subject } from 'rxjs';
import { closeGuard } from './dialog-close';

function fakeRef() {
  const backdrop = new Subject<MouseEvent>();
  const keys = new Subject<KeyboardEvent>();
  const ref = {
    disableClose: false,
    backdropClick: () => backdrop.asObservable(),
    keydownEvents: () => keys.asObservable(),
  };
  return { ref, backdrop, keys };
}

describe('closeGuard', () => {
  it('turns off Material closing and sends a backdrop click and Escape to the dialog’s own attempt', () => {
    const { ref, backdrop, keys } = fakeRef();
    const attempt = vi.fn();
    closeGuard(ref as unknown as MatDialogRef<unknown>, attempt);
    expect(ref.disableClose).toBe(true);
    backdrop.next(new MouseEvent('click'));
    expect(attempt).toHaveBeenCalledTimes(1);
    const escape = new KeyboardEvent('keydown', { key: 'Escape', cancelable: true });
    keys.next(escape);
    expect(attempt).toHaveBeenCalledTimes(2);
    expect(escape.defaultPrevented).toBe(true);
  });

  it('leaves other keys, Escape with a modifier and an Escape something inside took alone', () => {
    const { ref, keys } = fakeRef();
    const attempt = vi.fn();
    closeGuard(ref as unknown as MatDialogRef<unknown>, attempt);
    keys.next(new KeyboardEvent('keydown', { key: 'Enter' }));
    keys.next(new KeyboardEvent('keydown', { key: 'Escape', shiftKey: true }));
    const taken = new KeyboardEvent('keydown', { key: 'Escape', cancelable: true });
    taken.preventDefault();
    keys.next(taken);
    expect(attempt).not.toHaveBeenCalled();
  });

  it('does nothing without a dialog or with a stand-in ref', () => {
    expect(() => closeGuard(null, vi.fn())).not.toThrow();
    const standIn = { close: vi.fn() } as unknown as MatDialogRef<unknown>;
    expect(() => closeGuard(standIn, vi.fn())).not.toThrow();
  });
});
