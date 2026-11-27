import { TagListItem } from '../models/tag.model';

/** One item of a tag's menu: its text, and what to save when it is picked (`LabelOptionsService.save('tag')`). */
export interface TagMenuOption {
  label: string;
  /** What to save (omitted for Delete). */
  change?: object;
  /** Delete tag: confirmed by the page, then `LabelOptionsService.remove('tag')`. */
  remove?: boolean;
}

/** The Hide / Show and Delete items of a tag that carries `hidden` (only full sessions get it). */
export function tagMenuOptions(item: TagListItem): TagMenuOption[] {
  const hidden = (item.tag as { hidden?: unknown }).hidden;
  return typeof hidden === 'boolean'
    ? [{ label: hidden ? 'Show tag' : 'Hide tag', change: { hidden: !hidden } }, { label: 'Delete tag', remove: true }]
    : [];
}
