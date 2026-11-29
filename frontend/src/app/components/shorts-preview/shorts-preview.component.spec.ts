import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { ShortsPreviewComponent } from './shorts-preview.component';

describe('ShortsPreviewComponent', () => {
  it('plays the short under its title and closes with its button', async () => {
    const close = vi.fn();
    TestBed.configureTestingModule({
      providers: [
        { provide: MatDialogRef, useValue: { close } },
        { provide: MAT_DIALOG_DATA, useValue: { video: 'xizCjjwdhIw', title: 'Puppies' } },
      ],
    });
    const fixture = TestBed.createComponent(ShortsPreviewComponent);
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    expect(el.querySelector('.title')?.textContent?.trim()).toBe('Puppies');
    expect(el.querySelector('iframe')?.getAttribute('src')).toContain('/embed/xizCjjwdhIw?');
    (el.querySelector('.close') as HTMLButtonElement).click();
    expect(close).toHaveBeenCalled();
  });
});
