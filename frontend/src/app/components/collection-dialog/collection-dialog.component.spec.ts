import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { Collection, CollectionUpdateRequest } from '../../models/collection.model';
import { FULL_BUILD } from '../../testing/build-variant';
import {
  CollectionDialogComponent,
  CollectionDialogData,
  collectionDialogConfig,
  collectionDialogHeading,
} from './collection-dialog.component';

function col(id: string, name: string, parentIds: string[] = [], extra: object = {}): Collection {
  return { id, name, parentIds, topLevel: parentIds.length === 0, memberCount: 2, childCount: 0, entryCount: 2, ...extra };
}

const marvel = col('marvel', 'Marvel', ['sagas'], { description: 'Heroes' });
const data: CollectionDialogData = { collection: marvel, collections: [col('sagas', 'Sagas'), marvel, col('comfort', 'Comfort')] };

describe('CollectionDialogComponent', () => {
  let fixture: ComponentFixture<CollectionDialogComponent>;
  const close = vi.fn();
  let saved: CollectionUpdateRequest[];

  beforeEach(async () => {
    close.mockReset();
    TestBed.configureTestingModule({
      providers: [
        { provide: MAT_DIALOG_DATA, useValue: data },
        { provide: MatDialogRef, useValue: { close } },
      ],
    });
    fixture = TestBed.createComponent(CollectionDialogComponent);
    saved = [];
    fixture.componentInstance.saved.subscribe((s) => saved.push(s));
    await fixture.whenStable();
  });

  const el = () => fixture.nativeElement as HTMLElement;
  const nameInput = () => el().querySelector('input[name=name]') as HTMLInputElement;

  async function type(text: string): Promise<void> {
    nameInput().value = text;
    nameInput().dispatchEvent(new Event('input'));
    await fixture.whenStable();
  }

  it('is named by the collection and its config is a centred 440 px dialog that focuses its first field', () => {
    expect(collectionDialogHeading(marvel)).toBe('Edit "Marvel"');
    expect(el().querySelector('.heading')?.textContent).toBe('Edit "Marvel"');
    expect(collectionDialogConfig(data)).toMatchObject({
      width: '440px',
      panelClass: 'collection-dialog',
      ariaLabel: 'Edit "Marvel"',
      autoFocus: 'first-tabbable',
      restoreFocus: true,
    });
  });

  it('starts from the collection and has no Hidden switch, whatever the build', () => {
    expect(nameInput().value).toBe('Marvel');
    expect(el().querySelector('app-collection-form-options')).toBeNull();
    expect(el().querySelector('[role=switch]')).toBeNull();
    expect(el().querySelector('.submit')?.textContent?.trim()).toBe('Save');
  });

  it('Save sends only the changed fields', async () => {
    await type('Marvel Studios');
    (el().querySelector('.submit') as HTMLButtonElement).click();
    expect(saved).toEqual([{ name: 'Marvel Studios' }]);
    expect(close).not.toHaveBeenCalled();
  });

  it('Save without a change just closes, Cancel closes', () => {
    (el().querySelector('.submit') as HTMLButtonElement).click();
    expect(saved).toEqual([]);
    expect(close).toHaveBeenCalledTimes(1);
    (el().querySelector('.cancel') as HTMLButtonElement).click();
    expect(close).toHaveBeenCalledTimes(2);
  });

  it("shows the server's errors under the rows and waits while busy", async () => {
    fixture.componentRef.setInput('errors', { name: 'is too long' });
    fixture.componentRef.setInput('busy', true);
    await fixture.whenStable();
    expect(el().querySelector('[data-error-for=name]')?.textContent?.trim()).toBe('is too long');
    expect((el().querySelector('.submit') as HTMLButtonElement).disabled).toBe(true);
  });

  it.runIf(FULL_BUILD)('a hidden collection is edited without its flag being offered', () => {
    expect(el().textContent).not.toContain('Hidden');
  });
});
