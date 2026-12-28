import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { DocumentFileActionsComponent } from '@app/shared/document-file-actions.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { GuaranteeAnswer, LawPapers, PapersApi, WageAnswer, WageSituation } from './papers.api';
import { readNumber } from './subcontract-words';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const FIRST = 5;
/** argent-du-sous-traitant.md §8: asked, never answered by HYDRA. */
const QUESTIONS = [
  'Pour ce travail, avons-nous le droit de prendre un sous-traitant ?',
  'Ce contrat doit-il avoir une garantie ? De combien, et jusqu\'à quand ?',
  'Quel papier lui demander pour les salaires de ses ouvriers ?',
  'Pouvons-nous lui prêter notre chauffeur avec notre machine ?',
  'Si l\'acheteur public le paie directement, que devient notre dette ?',
];

/** T166 (PL-1 to PL-5): the guarantee, and « ses ouvriers sont payés » for each situation. Asked before paying; it never stops a payment and never says what the law asks. */
@Component({
  selector: 'app-law-papers',
  imports: [LoadingComponent, ButtonComponent, DateInputComponent, DocumentFileActionsComponent, ErrorComponent, FieldComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire la garantie et les réponses." (retry)="load()" /> }
    @else if (page(); as p) {
      <section aria-label="Garantie">
        <h2>Garantie</h2>
        <p class="hint">Avant un paiement, HYDRA rappelle ce qui n'est pas dit. Il ne bloque jamais.</p>
        <fieldset [disabled]="!p.canWrite || busy()">
          <legend class="sr">Avez-vous une garantie de ce sous-traitant ?</legend>
          @for (a of guarantees; track a.value) {
            <label><input type="radio" name="lp-guarantee" [checked]="answer() === a.value" (change)="choose(a.value)" /> {{ a.label }}</label>
          }
        </fieldset>
        @if (answer() === 'GIVEN') {
          <div class="two">
            <hydra-field label="Montant (TND)" for="lp-amount" [optional]="true"><input #m id="lp-amount" class="hy-input" inputmode="decimal" [disabled]="!p.canWrite" [value]="amount()" (input)="change(amount, m.value)" /></hydra-field>
            <hydra-field label="Valable jusqu'au" for="lp-until" [optional]="true"><hydra-date-input inputId="lp-until" [disabled]="!p.canWrite" [value]="until()" (valueChange)="change(until, $event)" /></hydra-field>
          </div>
        }
        @if (p.guarantee.ended && !dirty()) { <hydra-status tone="wait" label="Cette garantie est finie" /> }
        @if (p.guarantee.by) { <p class="hint">Dit par {{ p.guarantee.by }}, le {{ day(p.guarantee.at!.slice(0, 10)) }}.</p> }
        <div class="acts">
          @if (p.canWrite && dirty()) { <hydra-button icon="ok" label="Enregistrer la garantie" [busy]="busy()" (press)="save()" /> }
          @if (p.guarantee.documentId) { <app-document-file-actions [documentId]="p.guarantee.documentId" [autoLoadLatest]="true" /> }
          @else if (p.canWrite && p.guarantee.answer === 'GIVEN' && !dirty()) { <label class="link">Ajouter le papier de la garantie<input type="file" accept="image/*,application/pdf" (change)="guaranteeFile($event)" /></label> }
        </div>
      </section>

      <section aria-label="Ses ouvriers sont payés">
        <h2>Ses ouvriers sont-ils payés ?</h2>
        <p class="hint">Une réponse par situation. Joignez son papier signé, sans les noms ni les salaires de ses ouvriers.</p>
        @if (!p.situations.length) { <p>Aucune situation validée pour l'instant.</p> }
        <ul>
          @for (s of shown(); track s.id) {
            <li>
              <span class="what"><strong>Situation n° {{ s.number }}</strong><small>jusqu'au {{ day(s.to) }}</small></span>
              @if (p.canWrite) {
                <span class="said" role="group" [attr.aria-label]="'Ouvriers payés, situation n° ' + s.number">
                  @for (a of wages; track a.value) { <button type="button" [attr.aria-pressed]="s.answer === a.value" [disabled]="busy()" (click)="say(s, a.value)">{{ a.label }}</button> }
                </span>
              } @else { <hydra-status [tone]="s.answer === 'YES' ? 'ok' : 'wait'" [label]="word(s.answer)" /> }
              <span class="paper">
                @if (s.documentId) { <app-document-file-actions [documentId]="s.documentId" [autoLoadLatest]="true" /> }
                @else if (p.canWrite && s.answer === 'YES') { <label class="link">Ajouter son papier<input type="file" accept="image/*,application/pdf" (change)="workersFile(s, $event)" /></label> }
                @if (s.by) { <small>{{ s.by }}, le {{ day(s.at!.slice(0, 10)) }}</small> } @else { <small>Personne n'a répondu</small> }
              </span>
            </li>
          }
        </ul>
        @if (p.situations.length > first && !all()) { <div><hydra-button kind="quiet" icon="more" [label]="'Voir les ' + (p.situations.length - first) + ' plus anciennes'" (press)="all.set(true)" /></div> }
      </section>

      <details>
        <summary>Questions à poser à votre avocat</summary>
        <p class="hint">HYDRA ne connaît pas la réponse et n'affirme rien.</p>
        <ul class="questions">@for (q of questions; track q) { <li>{{ q }}</li> }</ul>
      </details>
    } @else { <hydra-loading shape="small" /> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-5); max-width: 860px; margin-block: var(--hy-5); }
    section { display: grid; gap: var(--hy-2); }
    h2, p, ul { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    fieldset { display: flex; flex-wrap: wrap; gap: var(--hy-4); margin: 0; padding: 0; border: 0; }
    fieldset label { display: inline-flex; gap: var(--hy-2); align-items: center; min-height: var(--hy-touch); cursor: pointer; }
    .two { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--hy-3); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-3); align-items: center; }
    ul { display: grid; padding: 0; list-style: none; }
    section li { display: grid; grid-template-columns: 170px auto minmax(0, 1fr); gap: var(--hy-1) var(--hy-4); align-items: center; padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
    .said { display: flex; gap: var(--hy-1); }
    .said button { min-height: var(--hy-touch); padding: var(--hy-1) var(--hy-3); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: inherit; cursor: pointer; }
    .said button[aria-pressed='true'] { border-color: var(--hy-brand); background: var(--hy-brand-soft); color: var(--hy-brand-strong); font-weight: 600; }
    button:focus-visible, summary:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    summary { min-height: var(--hy-touch); cursor: pointer; font-weight: 600; }
    .questions { gap: var(--hy-1); padding-inline-start: var(--hy-5); list-style: disc; }
    .link { position: relative; color: var(--hy-brand-strong); text-decoration: underline; cursor: pointer; }
    .link input, .sr { position: absolute; width: 1px; height: 1px; opacity: 0; }
    .link:focus-within { outline: 3px solid var(--hy-focus); }
    @media (max-width: 640px) { section li { grid-template-columns: minmax(0, 1fr) auto; } .paper { grid-column: 1 / -1; } }
  `,
})
export class LawPapersComponent {
  readonly contract = input.required<string>();
  /** Read again when the page is read again (a situation is validated). */
  readonly mark = input<unknown>();
  readonly changed = output<void>();
  private readonly api = inject(PapersApi);
  private readonly msgs = inject(MessageService);

  protected readonly guarantees: { value: GuaranteeAnswer; label: string }[] = [{ value: 'GIVEN', label: 'Reçue' }, { value: 'MISSING', label: 'Pas encore reçue' }, { value: 'NOT_NEEDED', label: 'Pas nécessaire' }];
  protected readonly wages: { value: WageAnswer; label: string }[] = [{ value: 'YES', label: 'Payés' }, { value: 'NO', label: 'Pas encore' }];
  protected readonly questions = QUESTIONS;
  protected readonly first = FIRST;
  protected readonly day = dateText;
  protected readonly page = signal<LawPapers | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly dirty = signal(false);
  protected readonly all = signal(false);
  protected readonly answer = signal<GuaranteeAnswer | null>(null);
  protected readonly amount = signal('');
  protected readonly until = signal('');
  protected readonly shown = computed(() => { const s = this.page()?.situations ?? []; return this.all() ? s : s.slice(0, FIRST); });

  constructor() { effect(() => { this.contract(); this.mark(); untracked(() => this.load()); }); }

  protected load(): void {
    this.failed.set(false);
    this.api.read(this.contract()).subscribe({
      next: p => {
        this.page.set(p);
        if (this.dirty()) return;                 // an answer on a situation does not empty the guarantee being typed
        this.answer.set(p.guarantee.answer);
        this.amount.set(p.guarantee.amount == null ? '' : String(p.guarantee.amount).replace('.', ','));
        this.until.set(p.guarantee.until ?? '');
      },
      error: () => this.failed.set(true),
    });
  }

  protected word(a: WageAnswer | null): string { return this.wages.find(w => w.value === a)?.label ?? 'Pas dit'; }
  protected change(field: { set(v: string): void }, value: string): void { field.set(value); this.dirty.set(true); }
  protected choose(a: GuaranteeAnswer): void { this.answer.set(a); this.dirty.set(true); }

  protected save(): void {
    const given = this.answer() === 'GIVEN', typed = given && !!this.amount().trim(), amount = typed ? readNumber(this.amount()) : null;
    if (typed && (amount == null || Number.isNaN(amount) || amount <= 0)) { this.msgs.add({ severity: 'warn', summary: 'Montant à corriger', detail: 'Écrivez un montant, par exemple 6 000.' }); return; }
    this.run(this.api.guarantee(this.contract(), { answer: this.answer(), amount, until: given ? this.until() || null : null, version: this.page()!.guarantee.version }), 'Garantie enregistrée', () => this.dirty.set(false));
  }

  /** The same answer pressed again takes it back: nobody has said any more. */
  protected say(s: WageSituation, a: WageAnswer): void { this.run(this.api.workers(s.id, s.answer === a ? null : a, s.version), s.answer === a ? 'Réponse retirée' : 'Réponse enregistrée'); }

  protected guaranteeFile(e: Event): void { const f = picked(e); if (f) this.run(this.api.guaranteeFile(this.contract(), f), 'Papier ajouté'); }
  protected workersFile(s: WageSituation, e: Event): void { const f = picked(e); if (f) this.run(this.api.workersFile(s.id, f), 'Papier ajouté'); }

  private run(call: Observable<void>, done: string, then?: () => void): void {
    this.busy.set(true);
    call.subscribe({
      next: () => { this.busy.set(false); then?.(); this.msgs.add({ severity: 'success', summary: done }); this.load(); this.changed.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }
}

function picked(e: Event): File | undefined { return (e.target as HTMLInputElement).files?.[0]; }
