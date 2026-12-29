import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { ControlPointsComponent } from '@app/shared/control-points.component';
import { DocumentFileActionsComponent } from '@app/shared/document-file-actions.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PickComponent } from '@app/shared/forms/pick.component';
import { ReasonButtonComponent } from '@app/shared/forms/reason-button.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { moneyText } from '@app/shared/ui/money.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { Proofs, SubcontractApi } from './subcontract.api';
import { readNumber } from './subcontract-words';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** « Contrat » (docs/modules/subcontract/contrat-signe.md SG1–SG5): signed or not, the buyer's approval, the clauses, who is paid, the price against the client's. */
@Component({
  selector: 'app-contract-proofs',
  imports: [LoadingComponent, ButtonComponent, ControlPointsComponent, DateInputComponent, DocumentFileActionsComponent, ErrorComponent, FieldComponent, PickComponent, ReasonButtonComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire les papiers du contrat." (retry)="load()" /> }
    @else if (page(); as p) {
      @if (p.points.length) { <hydra-control-points title="Ce qui manque avant de valider un attachement" [points]="shown()" /> }
      @else { <hydra-status tone="ok" label="Rien ne manque pour valider un attachement" /> }

      <section aria-label="Signature">
        <h2>Contrat signé</h2>
        @if (p.signedAt) {
          <p><hydra-status tone="ok" label="Signé" /> le {{ day(p.signedOn) }}, saisi par {{ p.signedBy ?? '—' }}. Les lignes et les prix changent seulement par un avenant.</p>
          <div class="acts">
            @if (p.contractDocumentId) { <app-document-file-actions [documentId]="p.contractDocumentId" [autoLoadLatest]="true" /> }
            @else if (p.canWrite) { <label class="link">Ajouter le contrat signé<input type="file" accept="image/*,application/pdf" (change)="file('CONTRACT', $event)" /></label> }
            @if (p.canUnsign) { <hydra-reason-button inputId="cp-unsign" label="Retirer la signature" ask="Pourquoi n'est-il pas signé ?" icon="redo" [busy]="busy()" (confirmed)="unsign($event)" /> }
          </div>
        } @else {
          <p><hydra-status tone="wait" label="Pas encore signé" /> {{ p.unsignReason ? 'Signature retirée : ' + p.unsignReason + '.' : 'Marquez-le signé quand les deux parties ont signé le papier.' }}</p>
          @if (p.canSign) {
            <div class="acts">
              <hydra-field label="Signé le" for="cp-day"><hydra-date-input inputId="cp-day" [value]="signedOn()" (valueChange)="signedOn.set($event)" /></hydra-field>
              @if (askReason()) { <hydra-field label="Motif pour signer avec des questions ouvertes" for="cp-open"><input #w id="cp-open" class="hy-input" maxlength="300" [value]="reason()" (input)="reason.set(w.value)" /></hydra-field> }
              <hydra-button icon="sign" label="Marquer signé" [busy]="busy()" [disabled]="!signedOn()" why="Écrivez la date de signature." (press)="sign()" />
            </div>
          }
        }
      </section>

      <section aria-label="Accord de l'acheteur public">
        <h2>Accord de l'acheteur public</h2>
        <p class="hint">Marché public : demandez à votre avocat s'il faut l'accord écrit de l'acheteur pour ce sous-traitant, puis dites-le ici.</p>
        <fieldset [disabled]="!p.canWrite">
          <legend class="sr">L'accord est-il nécessaire ?</legend>
          <label><input type="radio" name="cp-approval" [checked]="approval() === 'NEEDED'" (change)="set(approval, 'NEEDED')" /> Nécessaire</label>
          <label><input type="radio" name="cp-approval" [checked]="approval() === 'NOT_NEEDED'" (change)="set(approval, 'NOT_NEEDED')" /> Pas nécessaire</label>
        </fieldset>
        @if (approval() === 'NEEDED') {
          <div class="two">
            <hydra-field label="Accord reçu le" for="cp-ok" [optional]="true"><hydra-date-input inputId="cp-ok" [disabled]="!p.canWrite" [value]="approvedOn()" (valueChange)="set(approvedOn, $event)" /></hydra-field>
            <hydra-field label="Référence de l'accord" for="cp-ref" [optional]="true"><input #r id="cp-ref" class="hy-input" maxlength="80" [disabled]="!p.canWrite" [value]="approvalRef()" (input)="set(approvalRef, r.value)" /></hydra-field>
          </div>
          <div class="acts">
            @if (p.approvalDocumentId) { <app-document-file-actions [documentId]="p.approvalDocumentId" [autoLoadLatest]="true" /> }
            @else if (p.canWrite) { <label class="link">Ajouter l'accord signé<input type="file" accept="image/*,application/pdf" (change)="file('APPROVAL', $event)" /></label> }
          </div>
        }
      </section>

      <section aria-label="Clauses">
        <h2>Clauses vues dans le contrat</h2>
        <ul>@for (c of p.clauses; track c.id) { <li><label><input type="checkbox" [disabled]="!p.canWrite" [checked]="clauses().has(c.id)" (change)="turn(c.id)" /> {{ c.label }}</label></li> }</ul>
      </section>

      <section aria-label="Personne payée">
        <h2>Personne payée par ce contrat</h2>
        <p class="hint">Si le sous-traitant est aussi un utilisateur de HYDRA (associé, salarié), dites-le : il ne peut pas valider le travail qui le paie.</p>
        @if (p.canWrite) { <hydra-field label="Utilisateur" for="cp-payee" [optional]="true"><hydra-pick inputId="cp-payee" [options]="p.people" [chosen]="payeeName()" placeholder="Aucun" (picked)="set(payee, $event?.id ?? '')" /></hydra-field> }
        @else { <p>{{ p.payeeName ?? 'Aucun utilisateur' }}</p> }
      </section>

      <section aria-label="Prix">
        <h2>Prix par rapport au marché client</h2>
        <hydra-field label="Prix convenu : marché moins (%)" for="cp-pct" [optional]="true" help="« Marché moins 20 % » : écrivez 20. Vide : HYDRA prévient seulement si le prix dépasse celui du client.">
          <input #x id="cp-pct" class="hy-input" inputmode="decimal" [disabled]="!p.canWrite" [value]="below()" (input)="set(below, x.value)" />
        </hydra-field>
        @if (p.gaps.length) {
          <table>
            <thead><tr><th scope="col">Ligne</th><th scope="col">Prix HT</th><th scope="col">Client HT</th><th scope="col">Au plus</th></tr></thead>
            <tbody>@for (g of p.gaps; track $index) { <tr><th scope="row">{{ g.designation }}</th><td>{{ money(g.price) }}</td><td>{{ money(g.client) }}</td><td>{{ money(g.max) }}</td></tr> }</tbody>
          </table>
        }
        <p class="hint">Comparé seulement pour les lignes reliées à un article du bordereau, dans la même unité.</p>
      </section>
      @if (p.canWrite) { <div><hydra-button icon="ok" label="Enregistrer" [busy]="busy()" [disabled]="!dirty()" why="Rien n'a changé." (press)="save()" /></div> }
    } @else { <hydra-loading shape="small" /> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-5); max-width: 860px; }
    section { display: grid; gap: var(--hy-2); }
    h2, p, ul { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    ul { display: grid; gap: var(--hy-1); padding: 0; list-style: none; }
    fieldset { display: flex; flex-wrap: wrap; gap: var(--hy-4); margin: 0; padding: 0; border: 0; }
    fieldset label, li label { display: inline-flex; gap: var(--hy-2); align-items: center; min-height: var(--hy-touch); cursor: pointer; }
    .two { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--hy-3); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-3); align-items: end; }
    .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    table { border-collapse: collapse; }
    th, td { padding: var(--hy-1) var(--hy-3); border-bottom: 1px solid var(--hy-line); text-align: end; font-weight: 400; font-variant-numeric: tabular-nums; }
    th:first-child { text-align: start; }
    thead th { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 600; }
    .link { position: relative; color: var(--hy-brand-strong); text-decoration: underline; cursor: pointer; }
    .link input, .sr { position: absolute; width: 1px; height: 1px; opacity: 0; }
    .link:focus-within { outline: 3px solid var(--hy-focus); }
  `,
})
export class ContractProofsComponent {
  readonly contract = input.required<string>();
  /** Read again when the page is read again. */
  readonly mark = input<unknown>();
  readonly changed = output<void>();
  private readonly api = inject(SubcontractApi);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  protected readonly day = dateText;
  protected readonly money = moneyText;
  protected readonly page = signal<Proofs | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly dirty = signal(false);
  protected readonly signedOn = signal('');
  /** T177 (CF7): only when the company asks a reason to sign a contract with open questions. */
  protected readonly askReason = signal(false);
  protected readonly reason = signal('');
  protected readonly approval = signal('');
  protected readonly approvedOn = signal('');
  protected readonly approvalRef = signal('');
  protected readonly payee = signal('');
  protected readonly below = signal('');
  protected readonly clauses = signal<ReadonlySet<string>>(new Set());
  protected readonly payeeName = computed(() => this.page()?.people.find(x => x.id === this.payee())?.label ?? '');
  /** Here nothing is being validated: the reason is asked on the attachement. */
  protected readonly shown = computed(() => (this.page()?.points ?? []).map(p => (p.mode === 'REASON' ? { ...p, mode: 'WARN' as const, text: p.text + ' Un motif sera demandé.' } : p)));

  constructor() { effect(() => { this.contract(); this.mark(); untracked(() => this.load()); }); }

  protected load(): void {
    this.failed.set(false);
    this.api.proofs(this.contract()).subscribe({
      next: p => {
        this.page.set(p);
        this.signedOn.set(p.signedOn ?? new Date().toLocaleDateString('sv-SE', { timeZone: 'Africa/Tunis' }));
        this.approval.set(p.approval ?? ''); this.approvedOn.set(p.approvedOn ?? ''); this.approvalRef.set(p.approvalRef ?? ''); this.payee.set(p.payeeId ?? '');
        this.below.set(p.belowClientPct == null ? '' : String(p.belowClientPct).replace('.', ','));
        this.clauses.set(new Set(p.clauses.filter(c => c.present).map(c => c.id)));
        this.dirty.set(false);
      },
      error: () => this.failed.set(true),
    });
  }

  protected set(field: { set(v: string): void }, value: string): void { field.set(value); this.dirty.set(true); }

  protected turn(id: string): void {
    this.clauses.update(s => { const n = new Set(s); if (!n.delete(id)) n.add(id); return n; });
    this.dirty.set(true);
  }

  protected save(): void {
    const pct = readNumber(this.below());
    if (this.below().trim() && (pct == null || Number.isNaN(pct))) { this.msgs.add({ severity: 'warn', summary: 'Pourcentage à corriger', detail: 'Écrivez un nombre, par exemple 20.' }); return; }
    this.run(this.api.saveProofs(this.contract(), { approval: this.approval() || null, approvedOn: this.approvedOn() || null, approvalRef: this.approvalRef().trim() || null,
      payeeId: this.payee() || null, belowClientPct: this.below().trim() ? pct : null, clauses: [...this.clauses()], version: this.page()!.version }), 'Papiers du contrat enregistrés');
  }

  protected async sign(): Promise<void> {
    const yes = await this.asker.ask({ title: 'Marquer ce contrat signé ?', text: [this.page()!.points.find(p => p.code === 'SUB_PRICE_RULE')?.text, 'Ses lignes, ses quantités et ses prix ne changeront plus que par un avenant.'].filter(x => x).join(' '), yes: 'Oui, il est signé' });
    if (yes) this.run(this.api.sign(this.contract(), this.signedOn(), this.page()!.version, this.reason().trim() || null), 'Contrat marqué signé');
  }

  protected unsign(reason: string): void { this.run(this.api.unsign(this.contract(), reason, this.page()!.version), 'Signature retirée'); }

  protected file(paper: 'CONTRACT' | 'APPROVAL', e: Event): void {
    const f = (e.target as HTMLInputElement).files?.[0];
    if (f) this.run(this.api.proofFile(this.contract(), paper, f), 'Fichier ajouté');
  }

  private run(call: Observable<void>, done: string): void {
    this.busy.set(true);
    call.subscribe({
      next: () => { this.busy.set(false); this.msgs.add({ severity: 'success', summary: done }); this.changed.emit(); },
      error: e => { this.busy.set(false); if (e?.error?.code === 'CONTROL_REASON_NEEDED') this.askReason.set(true); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }
}
