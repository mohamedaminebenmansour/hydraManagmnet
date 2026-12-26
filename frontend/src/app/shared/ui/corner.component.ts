import { AfterViewInit, ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { ToastModule } from 'primeng/toast';
import { dress } from '@app/core/theme-parts';
import { Messages } from './messages.service';

/** The corner messages, brought after the page (T187): what was said before waits in `Messages`. */
@Component({
  selector: 'hydra-corner',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ToastModule],
  template: `<p-toast position="top-right" (onClose)="messages.closed($event.message)" />`,
})
export class CornerComponent implements AfterViewInit {
  protected readonly messages = inject(Messages);

  constructor() { dress(); }

  /** Once this drawing is over: a message said in the middle of it would wait for the next touch of the person to appear. */
  ngAfterViewInit(): void { setTimeout(() => this.messages.cornerOpened()); }
}
