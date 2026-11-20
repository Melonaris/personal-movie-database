/** Mirrors the backend's watch DTOs (controller/dto/watch). None of them has a `hidden` property. */
import { Entry, WatchthroughStatus } from './entry.model';
import { Season } from './tmdb.model';

/** One viewing of a movie. */
export interface WatchEvent {
  id: string;
  watchedOn: string;
  note?: string;
  createdAt: string;
}

/** Log (POST) or change (PUT) a viewing; the date defaults to today on POST and is required on PUT. */
export interface WatchEventRequest {
  watchedOn?: string;
  note?: string;
}

/**
 * One pass through a series. `seasonEpisodes`, `episodesWatched` and `totalEpisodes` are only there when the series has
 * season data (and, for the first two, progress).
 */
export interface Watchthrough {
  id: string;
  status: WatchthroughStatus;
  startedOn?: string;
  finishedOn?: string;
  currentSeason?: number;
  currentEpisode?: number;
  seasonEpisodes?: number;
  episodesWatched?: number;
  totalEpisodes?: number;
  createdAt: string;
}

/** The watchthroughs of a series (newest first) and its seasons. */
export interface Watchthroughs {
  items: Watchthrough[];
  seasons: Season[];
}

export interface StartWatchthroughRequest {
  startedOn?: string;
  currentSeason?: number;
  currentEpisode?: number;
}

/** Finishes or abandons a watchthrough; `finishedOn` defaults to the server's today. */
export interface EndWatchthroughRequest {
  finishedOn?: string;
}

/** Where the viewer is now; both `null` (or absent) clears the progress. */
export interface WatchthroughProgressRequest {
  currentSeason: number | null;
  currentEpisode: number | null;
}

/** A series with its watchthrough in progress. */
export interface ContinueWatchingItem {
  entry: Entry;
  watchthrough: Watchthrough;
}
