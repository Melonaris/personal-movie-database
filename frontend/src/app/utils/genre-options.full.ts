import { GenreListItem } from '../models/genre.model';

/** One item of a genre's menu: its text, and what to save when it is picked (`LabelOptionsService.save('genre')`). */
export interface GenreMenuOption {
  label: string;
  change: object;
}

/** The Hide / Show item of a genre that carries `hidden` (only full sessions get it). */
export function genreMenuOptions(item: GenreListItem): GenreMenuOption[] {
  const hidden = (item.genre as { hidden?: unknown }).hidden;
  return typeof hidden === 'boolean'
    ? [{ label: hidden ? 'Show genre' : 'Hide genre', change: { hidden: !hidden } }]
    : [];
}

/** The item with the saved change applied, so its card changes in place. */
export function withGenreChange(item: GenreListItem, change: object): GenreListItem {
  return { ...item, genre: { ...item.genre, ...(change as Record<string, unknown>) } };
}
