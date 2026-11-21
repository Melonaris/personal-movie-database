import { DOCUMENT } from '@angular/common';
import { TestBed } from '@angular/core/testing';
import { PageLoadService } from './page-load.service';

describe('PageLoadService', () => {
  let location: { pathname: string; assign: ReturnType<typeof vi.fn>; reload: ReturnType<typeof vi.fn> };
  let page: PageLoadService;

  beforeEach(() => {
    location = { pathname: '/', assign: vi.fn(), reload: vi.fn() };
    TestBed.configureTestingModule({ providers: [{ provide: DOCUMENT, useValue: { location } }] });
    page = TestBed.inject(PageLoadService);
  });

  it('loads a URL as a new page', () => {
    page.load('/login');
    expect(location.assign).toHaveBeenCalledExactlyOnceWith('/login');
  });

  it('loads the current page again', () => {
    location.pathname = '/entries/42';
    page.reload();
    expect(location.reload).toHaveBeenCalledOnce();
    expect(location.assign).not.toHaveBeenCalled();
  });

  it('loads the library instead of the login page (the guard sends a tab without a session back)', () => {
    location.pathname = '/login';
    page.reload();
    expect(location.assign).toHaveBeenCalledExactlyOnceWith('/');
    expect(location.reload).not.toHaveBeenCalled();
  });
});
