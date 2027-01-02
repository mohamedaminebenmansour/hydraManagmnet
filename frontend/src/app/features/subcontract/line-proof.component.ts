import { ChangeDetectionStrategy, Component, output, signal } from '@angular/core';
import { dateText } from '@app/shared/forms/date-text';
import { Door } from '@app/shared/list/grid.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { Evidence, EvidenceItem } from './subcontract.api';

/** PL2, PL3: the words on the line. Never « Voir la preuve » when no paper opens; nothing at all while HYDRA does not know. */
export function proofDoor(e: Evidence | undefined): Door | null {
  if (!e) return null;
  if (e.papers) return { label: 'Voir la preuve', open: true, note: e.missing ? `Il manque : ${e.missing}` : undefined };
  const label = `Pas de papier : ${e.missing ?? 'rien à montrer'}`;
  return e.items.length ? { label: 'Pas de papier : voir qui l\'a écrit', open: true, note: e.missing ?? undefined } : { label, open: false };
}

/** T434 (docs/modules/subcontract/preuve-de-ligne.md): what is behind one line of his account: the pictures, the files, who and when, and what is missing. */
@Component({
  selector: 'app-line-proof',
  imports: [IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="'La preuve : ' + title()" [(open)]="open">
      @if (of(); as e) {
        @if (e.missing) { <p class="missing"><hydra-icon name="late" /> {{ e.papers ? 'Il manque' : 'Pas de papier' }} : {{ e.missing }}.</p> }
        <ol>
          @for (i of e.items; track $index) {
            <li>
              <strong>{{ i.what }}</strong>
              <span class="facts">{{ facts(i) }}</span>
              @if (i.files.length) {
                <div class="files">
                  @for (f of i.files; track f.url) {
                    <a [href]="f.url" target="_blank" rel="noopener" [attr.aria-label]="'Ouvrir ' + f.name">
                      @if (f.image) { <img [src]="f.url" alt="" loading="lazy" /> } @else { <span><hydra-icon name="pdf" /> Ouvrir le fichier</span> }</a>
                  }
                </div>
              }
            </li>
          }
        </ol>
        @if (e.more) { <p class="facts">{{ e.more === 1 ? '1 autre saisie' : e.more + ' autres saisies' }} du chantier : <button type="button" (click)="open.set(false); all.emit()">voir les attachements</button></p> }
      }
    </hydra-panel>
  `,
  styles: `
    ol { display: grid; gap: var(--hy-3); margin: 0; padding: 0; list-style: none; }
    li { display: grid; gap: var(--hy-1); padding-bottom: var(--hy-3); border-bottom: 1px solid var(--hy-line); overflow-wrap: anywhere; }
    .facts { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .missing { display: flex; gap: var(--hy-2); margin: 0 0 var(--hy-3); padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-wait-soft); }
    .files { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    a { color: var(--hy-brand); }
    a:focus-visible, button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    img { display: block; width: 120px; height: 120px; object-fit: cover; border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    a span { display: flex; align-items: center; gap: var(--hy-2); min-height: 44px; padding: 0 var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    button { padding: 0; border: 0; background: none; color: var(--hy-brand-strong); font: inherit; text-decoration: underline; cursor: pointer; }
  `,
})
export class LineProofComponent {
  readonly all = output<void>();
  protected readonly open = signal(false);
  protected readonly title = signal('');
  protected readonly of = signal<Evidence | null>(null);

  show(title: string, e: Evidence | undefined): void {
    if (!e) return;
    this.title.set(title); this.of.set(e); this.open.set(true);
  }

  protected facts(i: EvidenceItem): string { return [i.who, i.day ? dateText(i.day) : '', i.note].filter(Boolean).join(' · '); }
}
