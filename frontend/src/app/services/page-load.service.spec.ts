import { DOCUMENT } from '@angular/common';
import { TestBed } from '@angular/core/testing';
import { PageLoadService } from './page-load.service';

describe('PageLoadService', () => {
  it('loads the current page again', () => {
    const location = { reload: vi.fn() };
    TestBed.configureTestingModule({ providers: [{ provide: DOCUMENT, useValue: { location } }] });
    TestBed.inject(PageLoadService).reload();
    expect(location.reload).toHaveBeenCalledOnce();
  });
});
