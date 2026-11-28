import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { FULL_BUILD } from '../../testing/build-variant';
import { EntryConflictWarningComponent, entryConflictWarningConfig } from './entry-conflict-warning.component';

const data = {
  title: 'Thor',
  conflict: { collections: [{ id: 'c1', name: 'Marvel' }, { id: 'c2', name: 'Phase 1' }], retry: { forceHidden: 'true' } },
};

describe('EntryConflictWarningComponent', () => {
  const close = vi.fn();

  function render() {
    close.mockReset();
    TestBed.configureTestingModule({
      providers: [
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: MatDialogRef, useValue: { close } },
      ],
    });
    const fixture = TestBed.createComponent(EntryConflictWarningComponent);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('the config carries the data', () => {
    expect(entryConflictWarningConfig(data).data).toBe(data);
  });

  it.runIf(!FULL_BUILD)('the normal stand-in draws nothing', () => {
    expect(render().textContent?.trim()).toBe('');
  });

  describe.runIf(FULL_BUILD)('full build', () => {
    it('asks about the entry, names the collections, and focuses Cancel', () => {
      const el = render();
      expect(el.querySelector('.heading')?.textContent).toBe('Hide "Thor"?');
      expect(el.querySelector('.text')?.textContent).toContain('Marvel, Phase 1');
      expect(entryConflictWarningConfig(data).autoFocus).toBe('.cancel');
    });

    it('Cancel closes with nothing, Force hidden with true', () => {
      const el = render();
      (el.querySelector('.cancel') as HTMLButtonElement).click();
      expect(close).toHaveBeenLastCalledWith();
      (el.querySelector('.force') as HTMLButtonElement).click();
      expect(close).toHaveBeenLastCalledWith(true);
    });
  });
});
