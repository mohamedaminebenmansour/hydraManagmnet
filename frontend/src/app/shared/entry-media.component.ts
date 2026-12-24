import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import type { SiteMedia } from '@app/core/models/site-entry.model';
import { IconComponent } from '@app/shared/ui/icon.component';

/** The photos, the PDF and the voice of a field entry. Beside the form that copies them, or on the page of the entry. */
@Component({
  selector: 'app-entry-media',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @for (m of media(); track m.id) {
      <figure>
        @if (m.mimeType === 'application/pdf') {
          <a [href]="m.url" target="_blank" rel="noopener"><hydra-icon name="pdf" /> Ouvrir le PDF</a>
        } @else if (m.mimeType.startsWith('audio/')) {
          <audio controls preload="none" [src]="m.url" aria-label="Message vocal"></audio>
        } @else {
          <a [href]="m.url" target="_blank" rel="noopener" aria-label="Ouvrir la photo en grand"><img [src]="m.url" alt="Photo de la saisie" /></a>
        }
        <figcaption>
          @if (m.imported) { <hydra-icon name="upload" /> Importée }
          @else if (m.mimeType.startsWith('audio/')) { <hydra-icon name="voice" /> Dit sur place }
          @else { <hydra-icon name="photo" /> Prise sur place }
        </figcaption>
      </figure>
    } @empty { <p><hydra-icon name="photo" /> Aucune photo</p> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); }
    figure, p { margin: 0; }
    img { display: block; max-width: 100%; max-height: 70vh; border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    audio { width: 100%; }
    a:focus-visible { outline: 3px solid var(--hy-focus); }
    figcaption { margin-top: var(--hy-1); color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    p { padding: var(--hy-5); border-radius: var(--hy-r); background: var(--hy-ground); color: var(--hy-ink-2); text-align: center; }
  `,
})
export class EntryMediaComponent {
  readonly media = input.required<SiteMedia[]>();
}
