import { TagListItem } from '../models/tag.model';

/** One item of a tag's menu: its text, and what to save when it is picked (`LabelOptionsService.save('tag')`). */
export interface TagMenuOption {
  label: string;
  change: object;
}

/** The menu items of a tag: none in the normal build (no menu at all there). */
export function tagMenuOptions(_item: TagListItem): TagMenuOption[] {
  return [];
}
