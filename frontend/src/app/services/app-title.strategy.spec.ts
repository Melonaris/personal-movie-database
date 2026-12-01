import { TestBed } from '@angular/core/testing';
import { Title } from '@angular/platform-browser';
import { Router, TitleStrategy, provideRouter } from '@angular/router';
import { AppTitleStrategy } from './app-title.strategy';

describe('AppTitleStrategy', () => {
  let router: Router;
  let title: Title;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'with', title: 'Library', children: [] },
          { path: 'without', children: [] },
        ]),
        { provide: TitleStrategy, useExisting: AppTitleStrategy },
      ],
    });
    router = TestBed.inject(Router);
    title = TestBed.inject(Title);
  });

  it('adds the app name after the route title', async () => {
    await router.navigateByUrl('/with');
    expect(title.getTitle()).toBe('Library · PMDB');
  });

  it('is just the app name for a route without a title', async () => {
    await router.navigateByUrl('/without');
    expect(title.getTitle()).toBe('PMDB');
  });
});
