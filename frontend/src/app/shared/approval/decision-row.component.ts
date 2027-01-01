import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import type { Decision } from '@app/core/services/decisions.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { moneyText } from '@app/shared/ui/money.component';
import { ACT, NEED_REASONS, REASONS, fileLink, nameOf, rulesOf, sinceText } from './decision-words';

/** One decision in a line (T69, design study §6): who receives and how much, for what, the paper, the rule, then « Valider » or « Refuser ». */
@Component({
  selector: 'hydra-decision-row',
  imports: [ButtonComponent, IconComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let d = item();
    @if (d.paper; as p) {
      <button type="button" class="paper" (click)="paper.emit()" [attr.aria-label]="'Voir le justificatif de ' + name()">
        @if (p.image && !broken()) { <img [src]="'/api/documents/' + p.documentId + '/revisions/' + p.revisionId + '/download'" alt="" loading="lazy" (error)="broken.set(true)" /> }
        @else { <hydra-icon name="document" /><small>Papier</small> }
      </button>
    } @else {
      <span class="paper" [class.no]="payment() && !d.hasPaper"><hydra-icon [name]="payment() ? 'document' : need() ? 'site' : 'buy'" />
        <small>{{ need() ? 'Chantier' : !payment() ? 'Achat' : d.hasPaper ? 'Au bureau' : 'Rien' }}</small></span>
    }
    <div class="text">
      <p class="top"><strong>{{ name() }}</strong> <strong class="sum">{{ amount() }}</strong></p>
      <p class="soft">{{ detail() }}</p>
      @if (d.work) { <p class="soft">{{ d.work }}</p> }
      @if (d.note) { <p>{{ d.note }}</p> }
      <p class="rules">
        @if (d.late) { <hydra-status tone="bad" label="En retard" /> }
        @for (r of rules(); track r.text) { <hydra-status [tone]="r.tone" [label]="r.text" [icon]="r.tone === 'wait' ? 'late' : undefined" /> }
      </p>
      @if (error()) { <p class="error" role="alert">{{ error() }}</p> }
    </div>
    <div class="acts">
      @if (peeks()) { <hydra-button label="Voir" (press)="see.emit()" /> }
      @else { <hydra-button label="Voir" [link]="file()" [params]="need() ? { demande: d.subjectId } : undefined" /> }
      <hydra-button label="Refuser" [disabled]="busy()" (press)="why.set(!why())" />
      <hydra-button [kind]="d.insteadOf ? 'plain' : 'main'" icon="approve" [label]="word()" [busy]="busy()" [disabled]="!d.canApprove" (press)="approve.emit()" />
    </div>
    @if (!d.canApprove) { <p class="note">Il faut un justificatif avant de valider.</p> }
    @if (asksWord()) {
      <div class="why" role="group" [attr.aria-label]="'Motif pour valider ' + name()">
        <span class="free"><input class="hy-input" #because aria-label="Motif pour valider" placeholder="Motif pour valider" maxlength="500" (keydown.enter)="give(because.value)" />
          <hydra-button kind="main" icon="approve" label="Valider avec ce motif" [disabled]="busy()" (press)="give(because.value)" /></span>
      </div>
    }
    @if (why()) {
      <div class="why" role="group" [attr.aria-label]="'Pourquoi refuser ' + name() + ' ?'">
        <b>Pourquoi ?</b>
        @for (r of reasons(); track r) { <hydra-button [label]="r" [disabled]="busy()" (press)="refuse.emit(r)" /> }
        <span class="free"><input class="hy-input" #text aria-label="Autre raison" placeholder="Autre raison" maxlength="300" (keydown.enter)="say(text.value)" />
          <hydra-button kind="danger" label="Refuser" [disabled]="busy()" (press)="say(text.value)" /></span>
      </div>
    }
  `,
  styles: `
    :host { display: grid; grid-template-columns: minmax(52px, auto) minmax(0, 1fr) auto; align-items: center; gap: var(--hy-1) var(--hy-4); padding: var(--hy-3) var(--hy-4);
      border-bottom: 1px solid var(--hy-line); }
    :host(:last-child) { border-bottom: 0; }
    p { margin: 0; }
    .paper { display: grid; place-items: center; align-content: center; gap: 2px; min-width: 52px; box-sizing: border-box; height: 64px; padding: 0; overflow: hidden; border: 1px solid var(--hy-line);
      border-radius: var(--hy-r-s); background: var(--hy-ground); color: var(--hy-ink-2); font: inherit; text-align: center; }
    button.paper { width: 52px; color: var(--hy-brand-strong); cursor: pointer; }
    button.paper:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    .paper img { width: 100%; height: 100%; object-fit: cover; }
    .paper small { font-size: var(--hy-text-s); line-height: 1.1; }
    .no { background: var(--hy-wait-soft); color: var(--hy-wait); font-weight: 600; }
    .top { display: flex; flex-wrap: wrap; gap: 0 var(--hy-4); font-size: var(--hy-text-l); overflow-wrap: anywhere; }
    .sum { white-space: nowrap; }
    .soft { color: var(--hy-ink-2); font-size: var(--hy-text-s); overflow-wrap: anywhere; }
    .rules { display: flex; flex-wrap: wrap; gap: var(--hy-1); }
    .rules:not(:empty) { margin-top: var(--hy-1); }
    .error, .note { font-weight: 600; font-size: var(--hy-text-s); }
    .error { color: var(--hy-bad); }
    .note { grid-column: 2 / -1; color: var(--hy-wait); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .why { grid-column: 2 / -1; display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); padding-top: var(--hy-2); }
    .free { display: flex; flex: 1 1 260px; gap: var(--hy-2); }
    .free input { flex: 1; min-width: 0; }
    /* The room of the list itself (decisions.component.ts), not of the window: beside the cards of « Accueil » it is narrow on a small laptop too. */
    @container (max-width: 640px) {
      :host { grid-template-columns: minmax(52px, auto) minmax(0, 1fr); }
      .acts, .why, .note { grid-column: 1 / -1; }
      .acts { padding-top: var(--hy-2); }
      .acts hydra-button { flex: 1; }
      .top { justify-content: space-between; }
    }
  `,
})
export class DecisionRowComponent {
  readonly item = input.required<Decision>();
  readonly busy = input(false);
  readonly error = input('');
  /** T343: « Voir » opens what is decided here, not another page. */
  readonly peeks = input(false);
  /** The company asks for a word before this yes (T431): asked only after the server said so. */
  readonly asksWord = input(false);
  readonly approveWith = output<string>();
  readonly approve = output<void>();
  readonly refuse = output<string>();
  readonly paper = output<void>();
  readonly see = output<void>();

  protected readonly need = computed(() => this.item().subjectType === 'SITE_REQUEST');
  protected readonly reasons = computed(() => (this.need() ? NEED_REASONS : REASONS));
  protected readonly why = signal(false);
  protected readonly broken = signal(false);
  protected readonly name = computed(() => nameOf(this.item()));
  protected readonly payment = computed(() => this.item().subjectType === 'CASH_MOVEMENT');
  protected readonly amount = computed(() => (this.item().amount == null ? '' : moneyText(this.item().amount) + '\u00a0TND'));
  protected readonly rules = computed(() => rulesOf(this.item()));
  protected readonly file = computed(() => fileLink(this.item()));
  protected readonly word = computed(() => ACT[this.item().act].button);
  protected readonly detail = computed(() => {
    const d = this.item();
    const label = d.what === this.name() ? null : d.what;
    const what = d.invoice && !label?.includes(d.invoice) ? [`Facture ${d.invoice}`, label] : [label];
    return [...what, d.projectName, d.askedBy ? `demandé par ${d.askedBy}` : null, d.since ? `attend ${sinceText(d.since)}` : null].filter(Boolean).join(' · ');
  });

  protected give(word: string): void { if (word.trim().length >= 3 && !this.busy()) this.approveWith.emit(word.trim()); }
  protected say(reason: string): void { if (reason.trim() && !this.busy()) this.refuse.emit(reason.trim()); }
}
