import { TagListItem } from '../models/tag.model';

/** One item of a tag's menu: its text, and what to save when it is picked (`LabelOptionsService.save('tag')`). */
export interface TagMenuOption {
  label: string;
  change: object;
}

/** The Hide / Show item of a tag that carries `hidden` (only full sessions get it). */
export function tagMenuOptions(item: TagListItem): TagMenuOption[] {
  const hidden = (item.tag as { hidden?: unknown }).hidden;
  return typeof hidden === 'boolean'
    ? [{ label: hidden ? 'Show tag' : 'Hide tag', change: { hidden: !hidden } }]
    : [];
}
