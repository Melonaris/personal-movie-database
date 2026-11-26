import { GenreListItem } from '../models/genre.model';

/** One item of a genre's menu: its text, and what to save when it is picked (`LabelOptionsService.save('genre')`). */
export interface GenreMenuOption {
  label: string;
  change: object;
}

/** The menu items of a genre: none in the normal build (no menu at all there). */
export function genreMenuOptions(_item: GenreListItem): GenreMenuOption[] {
  return [];
}

/** The item after a saved change: unchanged in the normal build, which never saves one. */
export function withGenreChange(item: GenreListItem, _change: object): GenreListItem {
  return item;
}
