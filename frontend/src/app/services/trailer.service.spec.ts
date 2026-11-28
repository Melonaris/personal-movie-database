import { TestBed } from '@angular/core/testing';
import { MatDialog } from '@angular/material/dialog';
import { TrailerService } from './trailer.service';

describe('TrailerService', () => {
  let trailers: TrailerService;

  beforeEach(() => {
    TestBed.configureTestingModule({});
    trailers = TestBed.inject(TrailerService);
  });

  afterEach(() => TestBed.inject(MatDialog).closeAll());

  it('opens for a YouTube key and for a stored Dailymotion key', () => {
    expect(trailers.open('dQw4w9WgXcQ')).not.toBeNull();
    expect(trailers.open('dailymotion:x8abc12', 'Heat')).not.toBeNull();
  });

  it('opens nothing for anything that is no stored key', () => {
    expect(trailers.open('x8abc12')).toBeNull();
    expect(trailers.open('dailymotion:')).toBeNull();
    expect(trailers.open('https://www.dailymotion.com/video/x8abc12')).toBeNull();
    expect(trailers.open(null)).toBeNull();
    expect(trailers.open(undefined)).toBeNull();
  });
});
