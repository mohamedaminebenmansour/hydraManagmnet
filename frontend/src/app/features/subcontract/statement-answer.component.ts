import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { todayInTunis } from '@app/features/field/site-day-words';
import { DocumentFileActionsComponent } from '@app/shared/document-file-actions.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PhotosComponent } from '@app/shared/forms/photos.component';
import { PickComponent } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { AnswerApi, Dispute, LineChoice, StatementAnswer } from './answer.api';

const OTHER = 'OTHER';

/** The one sentence that says where he stands, before he is paid. */
export function answerSentence(a: StatementAnswer): string {
  const open = a.disputes.filter(d => d.status === 'OPEN').length;
  if (a.state === 'CONTESTED') return `Il conteste ${open > 1 ? open + ' lignes' : 'une ligne'}. À décider avant de payer le reste.`;
  if (a.state === 'AGREED') return `Il est d'accord : ${moneyText(a.yes!.due)} dus, relevé signé le ${dateText(a.yes!.on)}.`;
  if (a.state === 'CHANGED') return `Il a dit oui le ${dateText(a.yes!.on)} pour ${moneyText(a.yes!.due)}. Le compte a changé depuis : redonnez-lui le relevé.`;
  return 'Il n\'a pas encore répondu. Donnez-lui le relevé, puis notez sa réponse.';
}

/** T169 (RL1 to RL5) « Sa réponse au relevé »: yes with the signed page, no line by line with his reason, and our decision. */
@Component({
  selector: 'app-statement-answer',
  imports: [ButtonComponent, DateInputComponent, DocumentFileActionsComponent, FieldComponent, IconComponent, PanelComponent, PhotosComponent, PickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (page(); as p) {
      <section aria-label="Sa réponse au relevé">
        <h2>Sa réponse au relevé</h2>
        <p class="state" [class.ok]="p.state === 'AGREED'" [class.wait]="p.state === 'CONTESTED' || p.state === 'CHANGED'"><hydra-icon [name]="p.state === 'AGREED' ? 'ok' : p.state === 'NONE' ? 'info' : 'late'" /> {{ sentence() }}</p>
        @if (p.yes) { <app-document-file-actions [documentId]="p.yes.documentId" [autoLoadLatest]="true" /> }
        @if (p.canWrite) {
          <div class="acts">
            @if (p.state !== 'AGREED' && p.state !== 'CONTESTED') { <hydra-button icon="ok" label="Il est d'accord" (press)="start('yes')" /> }
            <hydra-button [kind]="p.state === 'AGREED' ? 'quiet' : 'plain'" icon="problem" label="Il conteste une ligne" (press)="start('no')" />
          </div>
        }
        @if (p.disputes.length) {
          <ul>
            @for (d of p.disputes; track d.id) {
              <li>
                <span class="what"><strong>{{ d.text }}{{ d.amount === null ? '' : ' · ' + money(d.amount) }}</strong>
                  <span>Il dit : {{ d.reason }}</span>
                  <small>{{ d.by }}, le {{ day(d.at.slice(0, 10)) }}</small>
                  @if (d.status !== 'OPEN') { <span class="answer">{{ d.status === 'KEPT' ? 'On garde la ligne' : 'Il a raison' }} : {{ d.answer }}<small>{{ d.decidedBy }}, le {{ day(d.decidedAt!.slice(0, 10)) }}</small></span> }
                  @else if (d.kind === 'CHARGE') { <small class="wait">Pas déduite tant que personne n'a décidé.</small> }</span>
                @if (d.documentId) { <app-document-file-actions [documentId]="d.documentId" [autoLoadLatest]="true" /> }
                @if (d.status === 'OPEN' && p.canDecide) { <hydra-button kind="main" icon="ok" label="Décider" (press)="open(d)" /> }
              </li>
            }
          </ul>
        }
      </section>

      <hydra-panel [title]="title()" [open]="form() !== ''" (openChange)="$event || form.set('')" [dirty]="!!words() || !!files().length">
        <div class="form">
          @if (form() === 'yes') {
            <p>Son compte dit : <strong>{{ money(p.due) }}</strong> dus. Son accord vaut pour ce montant.</p>
            <hydra-field label="Signé le" for="sa-day"><hydra-date-input inputId="sa-day" [value]="date()" (valueChange)="date.set($event)" /></hydra-field>
            <hydra-photos label="Relevé signé" hint="obligatoire" [max]="1" [pdf]="true" [(files)]="files" />
          } @else if (form() === 'no') {
            <hydra-field label="Ligne contestée" for="sa-line" help="Le numéro est celui du relevé PDF.">
              <hydra-pick inputId="sa-line" [options]="options()" [chosen]="line()?.text ?? ''" placeholder="Chercher une ligne" (picked)="pick($event?.id)" /></hydra-field>
            <hydra-field label="Ce qu'il dit" for="sa-why"><textarea #w id="sa-why" class="hy-input" rows="3" maxlength="500" [value]="words()" (input)="words.set(w.value)"></textarea></hydra-field>
            @if (line()?.kind === 'CHARGE') { <p class="hint">Cette déduction ne comptera plus tant que personne n'a décidé.</p> }
            <hydra-photos label="Son papier" hint="facultatif" [max]="1" [pdf]="true" [(files)]="files" />
          } @else if (dispute(); as d) {
            <p><strong>{{ d.text }}</strong><br />Il dit : {{ d.reason }}</p>
            <fieldset><legend>Notre décision</legend>
              <label class="why"><input type="radio" name="sa-dec" [checked]="keep()" (change)="keep.set(true)" /><span>On garde la ligne<small>{{ d.kind === 'CHARGE' ? 'La déduction compte de nouveau.' : 'Rien ne change sur son compte.' }}</small></span></label>
              <label class="why"><input type="radio" name="sa-dec" [checked]="!keep()" (change)="keep.set(false)" /><span>Il a raison<small>{{ rightText(d) }}</small></span></label>
            </fieldset>
            <hydra-field label="Votre réponse" for="sa-ans" help="Il la lira sur son prochain relevé."><textarea #a id="sa-ans" class="hy-input" rows="3" maxlength="500" [value]="words()" (input)="words.set(a.value)"></textarea></hydra-field>
          }
          @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
        </div>
        <hydra-button foot kind="main" icon="ok" [label]="form() === 'decide' ? 'Enregistrer la décision' : 'Enregistrer sa réponse'" [busy]="busy()" (press)="save()" />
      </hydra-panel>
    }
  `,
  styles: `
    section { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); margin: var(--hy-4) 0; padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    h2, p, ul { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    .state, .bad { display: flex; gap: var(--hy-2); font-weight: 600; }
    .ok { color: var(--hy-ok); }
    .wait { color: var(--hy-wait); }
    .bad { color: var(--hy-bad); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    ul { padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2) var(--hy-4); padding: var(--hy-3) 0; border-top: 1px solid var(--hy-line); }
    .what { display: grid; flex: 1 1 260px; min-width: 0; gap: var(--hy-1); overflow-wrap: anywhere; }
    .answer { padding-inline-start: var(--hy-3); border-inline-start: 3px solid var(--hy-line); }
    small, .hint { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 500; }
    small.wait { color: var(--hy-wait); }
    .form { display: grid; gap: var(--hy-4); }
    textarea { width: 100%; resize: vertical; }
    fieldset { display: grid; gap: var(--hy-2); margin: 0; padding: 0; border: 0; }
    legend { padding: 0 0 var(--hy-2); font-weight: 600; }
    .why { display: flex; gap: var(--hy-3); align-items: flex-start; min-height: var(--hy-touch); padding: var(--hy-2) var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); font-weight: 600; cursor: pointer; }
    .why input { flex: none; width: 20px; height: 20px; margin: 2px 0 0; accent-color: var(--hy-brand); }
  `,
})
export class StatementAnswerComponent {
  readonly contract = input.required<string>();
  /** Anything that changes when the account does: read again. */
  readonly version = input<unknown>();
  readonly changed = output<void>();
  private readonly api = inject(AnswerApi);
  private readonly msgs = inject(MessageService);
  private id = '';
  protected readonly page = signal<StatementAnswer | null>(null);
  protected readonly form = signal<'' | 'yes' | 'no' | 'decide'>('');
  protected readonly date = signal('');
  protected readonly files = signal<File[]>([]);
  protected readonly line = signal<LineChoice | null>(null);
  protected readonly words = signal('');
  protected readonly dispute = signal<Dispute | null>(null);
  protected readonly keep = signal(true);
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  protected readonly money = moneyText;
  protected readonly day = dateText;
  protected readonly sentence = computed(() => this.page() ? answerSentence(this.page()!) : '');
  protected readonly title = computed(() => this.form() === 'yes' ? 'Il est d\'accord' : this.form() === 'no' ? 'Il conteste une ligne' : 'Décider');
  protected readonly options = computed(() => [...(this.page()?.choices ?? []).map(c => ({ id: c.kind + ':' + c.refId, label: `${c.code} · ${c.text}`, detail: c.amount == null ? '' : moneyText(c.amount) })),
    { id: OTHER, label: 'Autre chose', detail: 'Pas une ligne du relevé' }]);

  constructor() { effect(() => { this.version(); this.api.read(this.contract()).subscribe({ next: p => this.page.set(p), error: () => this.page.set(null) }); }); }

  protected start(form: 'yes' | 'no'): void {
    this.id = crypto.randomUUID();
    this.date.set(todayInTunis());
    this.line.set(null);
    this.reset(form);
  }

  protected open(d: Dispute): void { this.dispute.set(d); this.keep.set(true); this.reset('decide'); }

  private reset(form: 'yes' | 'no' | 'decide'): void { this.words.set(''); this.files.set([]); this.problem.set(''); this.form.set(form); }

  protected pick(id: string | undefined): void {
    this.line.set(id === OTHER ? { kind: 'OTHER', refId: '', code: '', text: 'Autre chose', amount: null } : this.page()!.choices.find(c => c.kind + ':' + c.refId === id) ?? null);
  }

  protected rightText(d: Dispute): string {
    return d.kind === 'CHARGE' ? 'La déduction est abandonnée. Pour changer seulement le prix : onglet « Déductions ».'
      : d.kind === 'ATTACHMENT' ? 'La quantité se corrige dans le prochain attachement.' : d.kind === 'PAYMENT' ? 'Le paiement se corrige dans « Argent ».' : 'À faire à côté : écrivez quoi.';
  }

  protected save(): void {
    const form = this.form(), words = this.words().trim();
    const wrong = form === 'yes' ? (this.files().length ? '' : 'Ajoutez la photo du relevé signé.') : form === 'no' && !this.line() ? 'Choisissez la ligne qu\'il conteste.'
      : words.length < 3 ? (form === 'no' ? 'Écrivez ce qu\'il dit.' : 'Écrivez votre réponse.') : '';
    this.problem.set(wrong);
    if (wrong || this.busy()) return;
    const c = this.contract(), l = this.line();
    const call: Observable<void> = form === 'yes' ? this.api.yes(c, { id: this.id, day: this.date() }, this.files()[0])
      : form === 'no' ? this.api.no(c, { id: this.id, kind: l!.kind, refId: l!.refId || null, reason: words }, this.files()[0]) : this.api.decide(this.dispute()!.id, this.keep() ? 'KEPT' : 'CORRECTED', words);
    this.busy.set(true);
    call.subscribe({
      next: () => { this.busy.set(false); this.form.set(''); this.msgs.add({ severity: 'success', summary: 'Enregistré', detail: 'Son compte est à jour.' }); this.changed.emit(); },
      error: e => { this.busy.set(false); this.problem.set(serverMessage(e, 'Pas enregistré. Réessayez : ce ne sera pas compté deux fois.')); },
    });
  }
}
