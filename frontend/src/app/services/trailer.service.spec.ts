import { DOCUMENT } from '@angular/common';
import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import type { MockInstance } from 'vitest';
import { TrailerService } from './trailer.service';

describe('TrailerService', () => {
  let trailers: TrailerService;
  let windowOpen: MockInstance<Window['open']>;

  beforeEach(() => {
    TestBed.configureTestingModule({});
    // never open a real tab: the document's window gets a stubbed `open`
    windowOpen = vi.spyOn(TestBed.inject(DOCUMENT).defaultView!, 'open').mockReturnValue(null);
    trailers = TestBed.inject(TrailerService);
  });

  afterEach(() => {
    TestBed.inject(MatDialog).closeAll();
    windowOpen.mockRestore();
  });

  it('opens the overlay for a YouTube key and no tab', () => {
    const dialog = TestBed.inject(MatDialog);
    const open = vi.spyOn(dialog, 'open');
    expect(trailers.open('dQw4w9WgXcQ', 'Heat')).not.toBeNull();
    expect(open).toHaveBeenCalledTimes(1);
    expect(windowOpen).not.toHaveBeenCalled();
  });

  it('opens the Dailymotion page in a new tab for a Dailymotion key and no overlay', () => {
    const open = vi.spyOn(TestBed.inject(MatDialog), 'open');
    expect(trailers.open('dailymotion:x8abc12', 'Heat')).toBeNull();
    expect(windowOpen).toHaveBeenCalledTimes(1);
    expect(windowOpen).toHaveBeenCalledWith(
      'https://www.dailymotion.com/video/x8abc12',
      '_blank',
      'noopener,noreferrer',
    );
    expect(open).not.toHaveBeenCalled();
  });

  it('opens nothing for anything that is no stored key', () => {
    const open = vi.spyOn(TestBed.inject(MatDialog), 'open');
    expect(trailers.open('x8abc12')).toBeNull();
    expect(trailers.open('dailymotion:')).toBeNull();
    expect(trailers.open('https://www.dailymotion.com/video/x8abc12')).toBeNull();
    expect(trailers.open('https://www.youtube.com/watch?v=dQw4w9WgXcQ')).toBeNull();
    expect(trailers.open(null)).toBeNull();
    expect(trailers.open(undefined)).toBeNull();
    expect(open).not.toHaveBeenCalled();
    expect(windowOpen).not.toHaveBeenCalled();
  });
});
