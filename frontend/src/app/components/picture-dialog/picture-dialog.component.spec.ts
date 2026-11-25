import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { PictureDialogComponent, pictureDialogHeading } from './picture-dialog.component';

describe('PictureDialogComponent', () => {
  let fixture: ComponentFixture<PictureDialogComponent>;
  const close = vi.fn();

  beforeEach(async () => {
    close.mockReset();
    TestBed.configureTestingModule({
      providers: [
        { provide: MAT_DIALOG_DATA, useValue: { person: { id: 'p1', name: 'Val Kilmer', tmdbProfilePath: '/v.jpg' } } },
        { provide: MatDialogRef, useValue: { close } },
      ],
    });
    fixture = TestBed.createComponent(PictureDialogComponent);
    await fixture.whenStable();
  });

  const el = () => fixture.nativeElement as HTMLElement;

  it("names the actor and offers TMDB's photo, the own URL and Keep empty", () => {
    expect(pictureDialogHeading({ id: 'p1', name: 'Val Kilmer' })).toBe('Picture of Val Kilmer');
    expect(el().querySelector('.heading')?.textContent).toBe('Picture of Val Kilmer');
    expect(el().querySelector('button.use-tmdb')).not.toBeNull();
    expect(el().querySelector('mat-label')?.textContent).toBe('Your own image URL');
    expect(el().querySelector('button.close')?.textContent?.trim()).toBe('Keep empty');
  });

  it('emits the chosen URL and closes on Keep empty', () => {
    const chosen: string[] = [];
    fixture.componentInstance.chosen.subscribe((u) => chosen.push(u));
    (el().querySelector('button.use-tmdb') as HTMLButtonElement).click();
    expect(chosen).toEqual(['https://image.tmdb.org/t/p/w185/v.jpg']);
    expect(close).not.toHaveBeenCalled();
    (el().querySelector('button.close') as HTMLButtonElement).click();
    expect(close).toHaveBeenCalledTimes(1);
  });

  it("shows the server's error", async () => {
    fixture.componentRef.setInput('error', 'Not found.');
    await fixture.whenStable();
    expect(el().querySelector('.form-error')?.textContent).toBe('Not found.');
  });
});
