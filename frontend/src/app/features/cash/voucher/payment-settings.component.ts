import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { ButtonModule } from 'primeng/button';
import { InputTextModule } from 'primeng/inputtext';
import { SelectModule } from 'primeng/select';
import { PAYMENT_MODE_OPTIONS } from '@app/core/models/cash.model';
import { BON_BLOCKS, PROOF_OPTIONS, PayMode, PaySettings, settingsProblem } from '@app/core/models/voucher.model';
import { serverMessage } from '@app/core/services/bank.service';
import { VoucherService } from '@app/core/services/voucher.service';
import { FieldsEditorComponent } from './fields-editor.component';

/** An empty footer is the same as none. */
const print = (s: PaySettings) => JSON.stringify({ ...s, footer: s.footer || null });

/**
 * V1.9 (D150) — « Modes de paiement et modèle du bon », for who holds ORG_SETTINGS. HYDRA comes with the usual modes: a
 * small company never needs this page, a big one adapts everything here.
 */
@Component({
  selector: 'app-payment-settings',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, ButtonModule, InputTextModule, SelectModule, FieldsEditorComponent],
  template: `
    <section class="page">
      <header class="head">
        <div>
          <a [routerLink]="'/tresorerie/bons'"><i class="pi pi-angle-left" aria-hidden="true"></i> Bons pour paiement</a>
          <h1><i class="pi pi-sliders-h" aria-hidden="true"></i> Modes de paiement et modèle du bon</h1>
          <p>Les bons déjà créés ne changent pas.</p>
        </div>
        @if (s()) {
          <div class="btns">
            <button pButton type="button" label="Voir un exemple" icon="pi pi-file-pdf" [outlined]="true" [loading]="opening()"
                    [disabled]="dirty()" (click)="sample()"></button>
            <button pButton type="button" label="Enregistrer" icon="pi pi-save" [loading]="saving()" [disabled]="!dirty() || !!problem()"
                    (click)="save()"></button>
          </div>
        }
      </header>
      @if (error()) {
        <p class="warn">Réglages indisponibles. <button pButton type="button" label="Réessayer" size="small" [text]="true" (click)="load()"></button></p>
      }
      @if (s(); as x) {
        @if (dirty() && problem(); as p) { <p class="warn"><i class="pi pi-info-circle" aria-hidden="true"></i> {{ p }}</p> }
        @else if (dirty()) { <p class="muted">Modifications non enregistrées.</p> }

        <h2>Modes de paiement</h2>
        @for (m of x.modes; track $index) {
          <details class="mode" [class.off]="!m.active" [open]="!m.id">
            <summary>
              <strong>{{ m.label || 'Nouveau mode' }}</strong>
              <span class="muted">{{ proofLabel(m) }} · {{ m.fields.length }} champ(s)</span>
              @if (!m.active) { <span class="tag">Masqué</span> }
            </summary>
            <div class="grid">
              <label>Nom <input pInputText maxlength="60" [ngModel]="m.label" (ngModelChange)="setMode($index, { label: $event })" /></label>
              <label>Famille
                <p-select [options]="kinds" optionLabel="label" optionValue="value" [ngModel]="m.kind" [disabled]="!!m.id" appendTo="body"
                          (ngModelChange)="setMode($index, { kind: $event })" styleClass="w-100" />
              </label>
              <label>Justificatif attendu
                <p-select [options]="proofs" optionLabel="label" optionValue="value" [ngModel]="m.proof" appendTo="body"
                          (ngModelChange)="setMode($index, { proof: $event })" styleClass="w-100" />
              </label>
            </div>
            <h3>Champs à remplir</h3>
            <app-fields-editor [fields]="m.fields" (fieldsChange)="setMode($index, { fields: $event })" />
            <div class="btns">
              <button pButton type="button" label="Monter" icon="pi pi-arrow-up" size="small" [text]="true" [disabled]="$first" (click)="move($index)"></button>
              @if (m.id) {
                <button pButton type="button" [label]="m.active ? 'Masquer' : 'Afficher'" [icon]="m.active ? 'pi pi-eye-slash' : 'pi pi-eye'"
                        size="small" [text]="true" (click)="setMode($index, { active: !m.active })"></button>
              } @else {
                <button pButton type="button" label="Retirer" icon="pi pi-trash" size="small" severity="danger" [text]="true" (click)="drop($index)"></button>
              }
            </div>
          </details>
        }
        <button pButton type="button" label="Ajouter un mode de paiement" icon="pi pi-plus" [outlined]="true" (click)="addMode()"></button>

        <h2>Champs de tous les bons</h2>
        <p class="muted">Exemple : code analytique, service, n° de marché.</p>
        <app-fields-editor [fields]="x.fields" (fieldsChange)="set({ fields: $event })" />

        <h2>Modèle du bon</h2>
        <div class="grid">
          <label>Titre <input pInputText maxlength="60" [ngModel]="x.title" (ngModelChange)="set({ title: $event })" /></label>
          <label>Format
            <p-select [options]="['A5', 'A4']" [ngModel]="x.paper" (ngModelChange)="set({ paper: $event })" appendTo="body" styleClass="w-100" />
          </label>
          <label>Texte en bas de page <input pInputText maxlength="300" [ngModel]="x.footer" (ngModelChange)="set({ footer: $event })" /></label>
        </div>
        <fieldset>
          <legend>Afficher sur le bon</legend>
          @for (b of blocks; track b.value) {
            <label class="chk"><input type="checkbox" [ngModel]="!x.hidden.includes(b.value)" (ngModelChange)="block(b.value, $event)" /> {{ b.label }}</label>
          }
        </fieldset>
        <p class="muted">Le numéro, la date, le montant, le bénéficiaire, le projet et les visas sont toujours imprimés.</p>
      }
    </section>
  `,
  styles: [`
    .page { display: flex; flex-direction: column; gap: 10px; max-width: 960px; }
    .page > button { align-self: flex-start; }
    .head { display: flex; justify-content: space-between; align-items: flex-start; gap: 12px; flex-wrap: wrap; }
    .head a { color: #0f766e; text-decoration: none; font-weight: 600; font-size: 14px; }
    h1 { margin: 4px 0; font-size: 22px; font-weight: 800; display: flex; align-items: center; gap: 10px; }
    h2 { margin: 16px 0 0; font-size: 17px; }
    h3 { margin: 12px 0 2px; font-size: 14px; }
    .head p, .muted { margin: 0; color: #64748b; font-size: 14px; }
    .btns { display: flex; gap: 8px; flex-wrap: wrap; }
    .warn { margin: 0; color: #b45309; font-weight: 600; }
    .mode { border: 1px solid #e2e8f0; border-radius: 10px; background: #fff; padding: 10px 14px; }
    .mode.off { background: #f8fafc; }
    .mode.off strong { color: #64748b; }
    summary { cursor: pointer; }
    summary .muted { margin-inline-start: 10px; }
    .tag { margin-inline-start: 10px; font-size: 12px; font-weight: 700; padding: 2px 8px; border-radius: 999px; background: #e2e8f0; color: #475569; }
    .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 12px; margin-top: 10px; }
    .grid label { display: flex; flex-direction: column; gap: 4px; font-size: 13px; font-weight: 600; color: #475569; }
    fieldset { border: 0; padding: 0; margin: 6px 0 0; display: flex; gap: 6px 18px; flex-wrap: wrap; }
    legend { font-size: 13px; font-weight: 600; color: #475569; margin-bottom: 4px; }
    .chk { display: inline-flex; align-items: center; gap: 6px; min-height: 32px; }
    :host ::ng-deep .w-100 { width: 100%; }
  `],
})
export class PaymentSettingsComponent {
  private svc = inject(VoucherService);
  private msgs = inject(MessageService);
  private destroyRef = inject(DestroyRef);

  readonly kinds = PAYMENT_MODE_OPTIONS;
  readonly proofs = PROOF_OPTIONS;
  readonly blocks = BON_BLOCKS;
  s = signal<PaySettings | null>(null);
  private saved = signal('');
  /** Compared, not flagged: a field that writes back the same value is not a change. */
  dirty = computed(() => this.s() !== null && print(this.s()!) !== this.saved());
  saving = signal(false);
  opening = signal(false);
  error = signal(false);
  problem = computed(() => { const s = this.s(); return s ? settingsProblem(s) : null; });

  constructor() {
    this.load();
  }

  load(): void {
    this.error.set(false);
    this.svc.settings().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: s => this.show(s),
      error: () => this.error.set(true),
    });
  }

  private show(s: PaySettings): void {
    this.saved.set(print(s));
    this.s.set(s);
  }

  proofLabel(m: PayMode): string {
    return PROOF_OPTIONS.find(p => p.value === m.proof)?.label ?? '';
  }

  set(change: Partial<PaySettings>): void {
    this.s.update(s => s ? { ...s, ...change } : s);
  }

  setMode(i: number, change: Partial<PayMode>): void {
    this.set({ modes: this.s()!.modes.map((m, n) => n === i ? { ...m, ...change } : m) });
  }

  addMode(): void {
    this.set({ modes: [...this.s()!.modes, { id: null, kind: 'AUTRE', label: '', proof: 'DOCUMENT', active: true,
      fields: [{ key: 'ref', label: 'Référence', type: 'TEXT', required: false, options: [] }] }] });
  }

  drop(i: number): void {
    this.set({ modes: this.s()!.modes.filter((_, n) => n !== i) });
  }

  move(i: number): void {
    const modes = [...this.s()!.modes];
    [modes[i - 1], modes[i]] = [modes[i], modes[i - 1]];
    this.set({ modes });
  }

  block(value: string, shown: boolean): void {
    const hidden = this.s()!.hidden.filter(b => b !== value);
    this.set({ hidden: shown ? hidden : [...hidden, value] });
  }

  save(): void {
    const s = this.s();
    if (!s || this.problem()) return;
    this.saving.set(true);
    this.svc.saveSettings(s).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: saved => {
        this.saving.set(false);
        this.show(saved);
        this.msgs.add({ severity: 'success', summary: 'Réglages enregistrés', detail: 'Ils servent dès le prochain paiement.' });
      },
      error: err => {
        this.saving.set(false);
        this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail: serverMessage(err, 'Réessayez.') });
      },
    });
  }

  sample(): void {
    this.opening.set(true);
    this.svc.openSample().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => this.opening.set(false),
      error: () => {
        this.opening.set(false);
        this.msgs.add({ severity: 'error', summary: 'Exemple indisponible', detail: 'Réessayez dans un instant.' });
      },
    });
  }
}
