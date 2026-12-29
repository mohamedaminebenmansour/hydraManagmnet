import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { IconComponent } from '@app/shared/ui/icon.component';

/** T366 (attachement-papier.md AP3): the attachement with its metres, to sign. `<app-attachment-print [attachment]="id" />` */
@Component({
  selector: 'app-attachment-print',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<a [href]="'/api/subcontracts/attachments/' + attachment() + '/paper.pdf'" target="_blank" rel="noopener"><hydra-icon name="pdf" /> Imprimer l'attachement et ses métrés</a>`,
  styles: `a { display: inline-flex; gap: var(--hy-2); align-items: center; min-height: var(--hy-touch); color: var(--hy-brand-strong); font-weight: 600; }`,
})
export class AttachmentPrintComponent {
  readonly attachment = input.required<string>();
}
