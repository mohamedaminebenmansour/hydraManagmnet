import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, input, model } from '@angular/core';
import { Observable, catchError, map, of } from 'rxjs';
import { IconComponent } from '@app/shared/ui/icon.component';
import { FieldComponent } from './field.component';
import { FileInputComponent } from './file-input.component';

/**
 * T246: the one paper of a record. « Voir le papier » when it is there, and the place to give it or to replace it. The page sends the file after its record:
 * `sendPaper(http, url, file)`, which never loses the record when the file does not go.
 */
@Component({
  selector: 'hydra-paper',
  imports: [FieldComponent, FileInputComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (has()) { <a [href]="url()" target="_blank" rel="noopener"><hydra-icon name="document" /> Voir le papier</a> }
    @if (canWrite()) {
      <hydra-field [label]="has() ? 'Remplacer le papier' : 'Le papier'" [for]="inputId()" [optional]="true" [help]="has() ? 'L\\'ancien reste dans les documents du chantier.' : ''">
        <hydra-file-input [inputId]="inputId()" [(file)]="file" /></hydra-field>
    }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-2); }
    a { display: inline-flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); justify-self: start; color: var(--hy-brand-strong); font-weight: 600; }
  `,
})
export class PaperComponent {
  readonly inputId = input.required<string>();
  /** The address of the paper of this record. */
  readonly url = input('');
  readonly has = input(false);
  readonly canWrite = input(false);
  readonly file = model<File | null>(null);
}

/** false: the record is saved, its file did not go. */
export function sendPaper(http: HttpClient, url: string, file: File | null): Observable<boolean> {
  if (!file) return of(true);
  const body = new FormData();
  body.append('file', file, file.name);
  return http.post<void>(url, body).pipe(map(() => true), catchError(() => of(false)));
}
export const PAPER_LOST = { severity: 'warn', summary: 'Enregistré, sans le papier', detail: 'Le fichier n\'est pas parti : 10 Mo au plus, photo ou PDF. Ouvrez la ligne pour le remettre.', life: 10000 };
