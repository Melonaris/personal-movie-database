import {
  PLAYER_STATE,
  commandMessage,
  fromPlayer,
  isPlayingState,
  listeningMessage,
  progressOf,
  readPlayerMessage,
} from './youtube-player';

describe('YouTube player messages', () => {
  it('builds the listening and command messages (the format checked in step 30.1)', () => {
    expect(JSON.parse(listeningMessage())).toEqual({ event: 'listening', id: 1, channel: 'widget' });
    expect(JSON.parse(commandMessage('playVideo'))).toEqual({
      event: 'command',
      func: 'playVideo',
      args: [],
      id: 1,
      channel: 'widget',
    });
    expect(JSON.parse(commandMessage('seekTo', [0, true])).args).toEqual([0, true]);
  });

  it('reads the state, time, length and mute from infoDelivery, initialDelivery and onStateChange', () => {
    expect(
      readPlayerMessage(
        '{"event":"infoDelivery","info":{"playerState":1,"currentTime":2.5,"duration":8,"muted":false,"volume":100},"channel":"widget","id":1}',
      ),
    ).toEqual({ ready: true, state: 1, currentTime: 2.5, duration: 8, muted: false });
    expect(readPlayerMessage('{"event":"infoDelivery","info":{"muted":true}}')).toEqual({ ready: true, muted: true });
    expect(readPlayerMessage('{"event":"initialDelivery","info":{"playerState":-1}}')).toEqual({ ready: true, state: -1 });
    expect(readPlayerMessage('{"event":"onStateChange","info":0}')).toEqual({ ready: true, state: 0 });
    expect(readPlayerMessage('{"event":"onReady","info":null}')).toEqual({ ready: true });
    expect(readPlayerMessage({ event: 'alreadyInitialized' })).toEqual({ ready: true });
  });

  it('ignores anything that is no player message, and values of the wrong type', () => {
    for (const data of ['not json', '42', 'null', '{}', '{"event":3}', '{"event":"other"}', null, 7, { type: 'MEASURE' }]) {
      expect(readPlayerMessage(data)).toBeNull();
    }
    expect(readPlayerMessage('{"event":"infoDelivery","info":{"playerState":"1","currentTime":"2","muted":1}}')).toEqual({
      ready: true,
    });
  });

  it('accepts a message only from the current frame on the expected origin', () => {
    const frame = {} as Window;
    const other = {} as Window;
    const origin = 'https://www.youtube-nocookie.com';
    expect(fromPlayer({ origin, source: frame }, frame, origin)).toBe(true);
    expect(fromPlayer({ origin: 'https://www.youtube.com', source: frame }, frame, origin)).toBe(false);
    expect(fromPlayer({ origin: 'https://www.instagram.com', source: frame }, frame, origin)).toBe(false);
    expect(fromPlayer({ origin, source: other }, frame, origin)).toBe(false);
    expect(fromPlayer({ origin, source: null }, frame, origin)).toBe(false);
    expect(fromPlayer({ origin, source: frame }, null, origin)).toBe(false);
  });

  it('computes the progress and which states count as playing', () => {
    expect(progressOf(2, 8)).toBe(0.25);
    expect(progressOf(9, 8)).toBe(1);
    expect(progressOf(undefined, 8)).toBe(0);
    expect(progressOf(2, 0)).toBe(0);
    expect(isPlayingState(PLAYER_STATE.PLAYING)).toBe(true);
    expect(isPlayingState(PLAYER_STATE.BUFFERING)).toBe(true);
    for (const s of [PLAYER_STATE.PAUSED, PLAYER_STATE.ENDED, PLAYER_STATE.CUED, PLAYER_STATE.UNSTARTED, null]) {
      expect(isPlayingState(s)).toBe(false);
    }
  });
});
