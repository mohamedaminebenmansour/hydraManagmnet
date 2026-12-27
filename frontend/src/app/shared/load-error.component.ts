import { Component, EventEmitter, Input, Output } from '@angular/core';
import { ErrorComponent } from './ui/error.component';

/**
 * Old name of `hydra-error`, kept for the pages not redone yet. New screens use `hydra-error`.
 * <app-load-error message="Impossible de charger les tickets." (retry)="load()" />
 */
@Component({
    selector: 'app-load-error',
    imports: [ErrorComponent],
    template: `<hydra-error [text]="message" (retry)="retry.emit()" />`,
    styles: `:host { display: block; margin: var(--hy-2) 0; }`
})
export class LoadErrorComponent {
  @Input() message = 'Impossible de charger les données.';
  @Output() retry = new EventEmitter<void>();
}
