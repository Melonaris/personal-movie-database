import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Person } from '../../models/cast.model';
import { focusSuggestionInput } from '../../utils/suggestion-pictures';
import { PersonPictureComponent } from '../person-picture/person-picture.component';

/**
 * The picture on request at the right of an actor suggestion (review R55b, the user's design; plan.md → Feature 5
 * "Pictures by URL"). With a picture URL: an image icon ("Click to open image") that toggles a small thumbnail of this
 * actor's picture (`person-picture`, view only: `referrerpolicy="no-referrer"`, the stand-in graphic when it doesn't
 * load), which is only in the page while open. Without one: the struck-through icon ("No image available"), not
 * clickable. Nothing here selects the suggestion: no click (icon, thumbnail or struck-through icon) and no Enter /
 * Space on the icon reaches the row. The mouse leaves the focus in the input; the keyboard reaches the icon with Tab
 * from a highlighted row (`utils/suggestion-pictures.ts`). On the icon: Enter / Space toggle, Escape closes the open
 * thumbnail (otherwise returns to the input), Tab / Shift+Tab and the arrow keys return to the input. Inputs and
 * outputs only; the list's owner keeps which thumbnail is open. The icon's class is `PICTURE_BUTTON`.
 */
@Component({
  selector: 'app-suggestion-picture',
  imports: [MatIconModule, MatTooltipModule, PersonPictureComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './suggestion-picture.component.html',
  styleUrl: './suggestion-picture.component.scss',
  host: { '(click)': '$event.stopPropagation()' },
})
export class SuggestionPictureComponent {
  readonly person = input.required<Person>();
  /** Whether this row's thumbnail is open. */
  readonly open = input(false);
  /** The icon was clicked (or pressed): open or close this thumbnail. */
  readonly toggled = output<void>();

  protected onKeydown(event: KeyboardEvent): void {
    const button = event.currentTarget as HTMLElement;
    switch (event.key) {
      case 'Enter':
      case ' ':
        // the button's own click toggles; the row must not see the key (it would select the suggestion)
        event.stopPropagation();
        return;
      case 'Escape':
        event.preventDefault();
        event.stopPropagation();
        if (this.open()) {
          this.toggled.emit();
        } else {
          focusSuggestionInput(button);
        }
        return;
      case 'Tab':
      case 'ArrowUp':
      case 'ArrowDown':
        event.preventDefault();
        event.stopPropagation();
        focusSuggestionInput(button);
        return;
    }
  }
}
