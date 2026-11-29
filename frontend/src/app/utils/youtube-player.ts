/**
 * Talking to YouTube's embedded player without its script (step 30, plan.md → Feature 22 "Embeds and security", D1):
 * the frame is loaded with `enablejsapi=1&origin=<the app's origin>` and the two sides exchange JSON strings through
 * `postMessage` (the format below was checked in step 30.1; it is not officially documented, so it can break).
 *
 * - After the frame's `load` the app sends `{"event":"listening","id":1,"channel":"widget"}` (repeated until the
 *   player answers); the player then sends `initialDelivery`, `onReady` and, about every 250 ms,
 *   `{"event":"infoDelivery","info":{...}}` with any of `playerState`, `currentTime`, `duration`, `muted`.
 * - Commands: `{"event":"command","func":"<name>","args":[...],"id":1,"channel":"widget"}`.
 *
 * Messages are sent to the no-cookie origin only, and accepted only from that origin **and** the current frame.
 */

/** YouTube's player states (`playerState`). */
export const PLAYER_STATE = {
  UNSTARTED: -1,
  ENDED: 0,
  PLAYING: 1,
  PAUSED: 2,
  BUFFERING: 3,
  CUED: 5,
} as const;

export type PlayerFunction = 'playVideo' | 'pauseVideo' | 'mute' | 'unMute' | 'setVolume' | 'seekTo';

/** What a player message told: only the values it carried. */
export interface PlayerInfo {
  state?: number;
  currentTime?: number;
  duration?: number;
  muted?: boolean;
  /** The player answered at all (any accepted message): stop asking it to listen. */
  ready: true;
}

/** The message that asks the player to start sending its state. */
export function listeningMessage(): string {
  return JSON.stringify({ event: 'listening', id: 1, channel: 'widget' });
}

/** A command message. */
export function commandMessage(func: PlayerFunction, args: unknown[] = []): string {
  return JSON.stringify({ event: 'command', func, args, id: 1, channel: 'widget' });
}

/** Whether a `message` event comes from the current player frame on the expected origin. */
export function fromPlayer(
  event: { origin: string; source: unknown },
  frame: Window | null | undefined,
  origin: string,
): boolean {
  return !!frame && event.origin === origin && event.source === frame;
}

/** The values a player message carries, or null for anything that is no player message. */
export function readPlayerMessage(data: unknown): PlayerInfo | null {
  let message: unknown = data;
  if (typeof data === 'string') {
    try {
      message = JSON.parse(data);
    } catch {
      return null;
    }
  }
  if (typeof message !== 'object' || message === null) {
    return null;
  }
  const { event, info } = message as { event?: unknown; info?: unknown };
  if (typeof event !== 'string') {
    return null;
  }
  const read: PlayerInfo = { ready: true };
  if (event === 'onStateChange' && typeof info === 'number') {
    read.state = info;
  } else if ((event === 'infoDelivery' || event === 'initialDelivery') && typeof info === 'object' && info !== null) {
    const values = info as Record<string, unknown>;
    if (typeof values['playerState'] === 'number') read.state = values['playerState'];
    if (typeof values['currentTime'] === 'number') read.currentTime = values['currentTime'];
    if (typeof values['duration'] === 'number') read.duration = values['duration'];
    if (typeof values['muted'] === 'boolean') read.muted = values['muted'];
  } else if (event !== 'onReady' && event !== 'alreadyInitialized') {
    return null;
  }
  return read;
}

/** The share of the video played, 0 to 1 (0 while the length is unknown). */
export function progressOf(currentTime: number | undefined, duration: number | undefined): number {
  if (!currentTime || !duration || duration <= 0) {
    return 0;
  }
  return Math.min(1, Math.max(0, currentTime / duration));
}

/** The state counts as playing (the play button shows pause). */
export function isPlayingState(state: number | null | undefined): boolean {
  return state === PLAYER_STATE.PLAYING || state === PLAYER_STATE.BUFFERING;
}
