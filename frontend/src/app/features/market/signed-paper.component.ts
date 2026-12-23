import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { switchMap } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { DocumentFileActionsComponent } from '@app/shared/document-file-actions.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { ReasonButtonComponent } from '@app/shared/forms/reason-button.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { DecompteRow, Line } from './market.api';
import { qtyText, readNumber } from './market-words';
import { ProofsApi, SignedPage, SignedPaper } from './proofs.api';
import { FILE_LOST, sendFile } from './test-form.component';

/** The attachement signed by the client, next to its décompte (PF3, PF5): the cumul of the paper is the reference, every difference is said. */
@Component({
  selector: 'app-signed-paper',
  imports: [ButtonComponent, DateInputComponent, DocumentFileActionsComponent, FieldComponent, FileInputComponent, PanelComponent, ReasonButtonComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="card">
      <div class="head">
        <strong>Attachement signé du décompte n°{{ decompte().number }}</strong>
        @if (!paper()) { <hydra-status tone="wait" label="Pas encore reçu" /> }
        @else if (!paper()!.differences.length) { <hydra-status tone="ok" label="Mêmes quantités" /> }
        @else { <hydra-status tone="bad" [label]="paper()!.differences.length + (paper()!.differences.length === 1 ? ' écart' : ' écarts')" /> }
        @if (paper() && !paper()!.ourName) { <hydra-status tone="wait" label="Pas à notre nom" /> }
      </div>
      @if (paper(); as p) {
        <p>Signé le {{ day(p.signedOn) }} par {{ p.signatory }}{{ p.inNameOf ? ', au nom de ' + p.inNameOf : '' }}{{ p.reference ? ' · ' + p.reference : '' }}. Saisi par {{ p.by ?? '—' }}.</p>
        @if (p.differences.length) {
          <table>
            <thead><tr><th scope="col">Article</th><th scope="col">Signé</th><th scope="col">Décompte</th></tr></thead>
            <tbody>@for (x of p.differences; track x.key) { <tr><th scope="row">{{ x.designation }}</th><td>{{ qty(x.signed) }} {{ x.unit }}</td><td>{{ qty(x.billed) }} {{ x.unit }}</td></tr> }</tbody>
          </table>
          <p class="hint">Quantités cumulées. {{ p.issued ? 'Un décompte émis ne change plus : corrigez sur le suivant.' : 'Reprenez les quantités signées dans le brouillon, ou faites corriger le papier.' }}</p>
        }
        <div class="acts">
          @if (p.documentId) { <app-document-file-actions [documentId]="p.documentId" [autoLoadLatest]="true" /> }
          @else if (page().canWrite) { <label class="link">Ajouter le fichier<input type="file" accept="image/*,application/pdf" (change)="addFile(p, $event)" /></label> }
          @if (page().canWrite) { <hydra-reason-button inputId="signed-why" label="Annuler ce papier" [busy]="busy()" (confirmed)="cancel(p, $event)" /> }
        </div>
      } @else {
        <p class="hint">Le papier signé par le client fait foi : HYDRA compare ses quantités au décompte.</p>
        @if (page().canWrite) { <div class="acts"><hydra-button icon="sign" label="Saisir l'attachement signé" (press)="show()" /></div> }
      }
    </div>
    <hydra-panel [title]="'Attachement signé, décompte n°' + decompte().number" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        <hydra-field label="Signé le" for="sg-day"><hydra-date-input inputId="sg-day" [value]="signedOn()" (valueChange)="signedOn.set($event); dirty.set(true)" /></hydra-field>
        <hydra-field label="Qui a signé pour le client" for="sg-who"><input #w id="sg-who" class="hy-input" maxlength="120" [value]="signatory()" (input)="signatory.set(w.value); dirty.set(true)" /></hydra-field>
        <hydra-field label="Entreprise écrite sur le papier" for="sg-name" help="Le papier doit porter notre nom ou celui du groupement.">
          <input #n id="sg-name" class="hy-input" maxlength="160" list="sg-ours" [value]="inNameOf()" (input)="inNameOf.set(n.value); dirty.set(true)" />
          <datalist id="sg-ours">@for (o of page().ours; track o) { <option [value]="o"></option> }</datalist>
        </hydra-field>
        <hydra-field label="N° du papier" for="sg-ref" [optional]="true"><input #r id="sg-ref" class="hy-input" maxlength="80" [value]="reference()" (input)="reference.set(r.value); dirty.set(true)" /></hydra-field>
        <p class="hint">Recopiez la quantité <strong>cumulée</strong> de chaque article du papier. Laissez vide ce qui n'y est pas. Les quantités du décompte ne sont pas écrites d'avance : c'est le papier qu'on lit.</p>
        <ol>
          @for (l of rows(); track l.key) {
            <li><span>@if (l.articleNo) { <b>{{ l.articleNo }}</b> } {{ l.designation }}</span>
              <label><span class="sr">Cumul signé, {{ l.designation }}</span>
                <input #q class="hy-input num" inputmode="decimal" [value]="typed()[l.key] ?? ''" (input)="type(l.key, q.value)" /> {{ l.unit }}</label></li>
          }
        </ol>
        <hydra-field label="Papier signé" for="sg-file" [optional]="true" help="Photo ou PDF. Vous pouvez l'ajouter plus tard."><hydra-file-input inputId="sg-file" [(file)]="file" /></hydra-field>
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer le papier" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .card { display: grid; gap: var(--hy-2); padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .head, .acts { display: flex; flex-wrap: wrap; gap: var(--hy-3); align-items: center; }
    p { margin: 0; }
    .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    table { width: 100%; max-width: 760px; border-collapse: collapse; }
    th, td { padding: var(--hy-1) var(--hy-3); border-bottom: 1px solid var(--hy-line); text-align: end; font-weight: 400; font-variant-numeric: tabular-nums; }
    th:first-child { text-align: start; }
    thead th { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 600; }
    .form { display: grid; gap: var(--hy-4); }
    ol { display: grid; gap: var(--hy-2); margin: 0; padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: minmax(0, 1fr) 160px; gap: var(--hy-3); align-items: center; }
    li label { display: flex; gap: var(--hy-1); align-items: center; color: var(--hy-ink-2); }
    .num { text-align: end; }
    .sr { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    .link { position: relative; color: var(--hy-brand-strong); text-decoration: underline; cursor: pointer; }
    .link input { position: absolute; width: 1px; height: 1px; opacity: 0; }
    .link:focus-within { outline: 3px solid var(--hy-focus); }
  `,
})
export class SignedPaperComponent {
  readonly decompte = input.required<DecompteRow>();
  readonly lines = input.required<Line[]>();
  readonly page = input.required<SignedPage>();
  readonly today = input.required<string>();
  readonly changed = output<void>();
  private readonly api = inject(ProofsApi);
  private readonly msgs = inject(MessageService);
  protected readonly day = dateText;
  protected readonly qty = qtyText;
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly signedOn = signal('');
  protected readonly signatory = signal('');
  protected readonly inNameOf = signal('');
  protected readonly reference = signal('');
  protected readonly typed = signal<Partial<Record<string, string>>>({});
  protected readonly file = signal<File | null>(null);
  protected readonly paper = computed(() => this.page().papers.find(p => p.decompteId === this.decompte().id));
  /** Work already billed or in the draft first: this is what the paper lists. */
  protected readonly rows = computed(() => [...this.lines()].sort((a, b) => Number(!!(b.done || b.draft)) - Number(!!(a.done || a.draft))));

  protected show(): void {
    this.signedOn.set(this.today()); this.signatory.set(''); this.inNameOf.set(''); this.reference.set(''); this.typed.set({}); this.file.set(null);
    this.dirty.set(false);
    this.open.set(true);
  }

  protected type(key: string, text: string): void { this.typed.update(t => ({ ...t, [key]: text })); this.dirty.set(true); }

  protected save(): void {
    const lines = Object.entries(this.typed()).map(([key, t]) => ({ key, quantity: readNumber(t ?? '') })).filter(l => l.quantity != null) as { key: string; quantity: number }[];
    const missing = !this.signedOn() ? 'Indiquez le jour de la signature.' : this.signatory().trim().length < 2 ? 'Écrivez qui a signé pour le client.'
      : !lines.length ? 'Recopiez au moins une quantité signée.' : lines.some(l => Number.isNaN(l.quantity)) ? 'Une quantité n\'est pas un nombre.' : '';
    if (missing) { this.msgs.add({ severity: 'warn', summary: 'Papier incomplet', detail: missing }); return; }
    this.busy.set(true);
    const file = this.file();
    this.api.sign(this.decompte().id, { signedOn: this.signedOn(), signatory: this.signatory().trim(), inNameOf: this.inNameOf().trim() || null, reference: this.reference().trim() || null, lines })
      .pipe(switchMap(r => sendFile(file, f => this.api.signedFile(r.id, f)))).subscribe({
        next: kept => {
          this.busy.set(false); this.dirty.set(false); this.open.set(false);
          this.msgs.add(kept ? { severity: 'success', summary: 'Attachement signé enregistré' } : FILE_LOST);
          this.changed.emit();
        },
        error: e => this.fail(e),
      });
  }

  protected addFile(p: SignedPaper, e: Event): void {
    const f = (e.target as HTMLInputElement).files?.[0];
    if (f) this.api.signedFile(p.id, f).subscribe({ next: () => this.changed.emit(), error: x => this.fail(x) });
  }

  protected cancel(p: SignedPaper, reason: string): void {
    this.busy.set(true);
    this.api.cancelSigned(p.id, reason).subscribe({ next: () => { this.busy.set(false); this.changed.emit(); }, error: e => this.fail(e) });
  }

  private fail(e: unknown): void {
    this.busy.set(false);
    this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 });
  }
}
