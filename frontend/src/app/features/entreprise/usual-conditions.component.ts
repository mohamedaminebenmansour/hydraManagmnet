import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { PaperSettingsService, Usual } from '@app/core/services/paper-settings.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { SUPPLY_RULES, readNumber } from '@app/features/subcontract/subcontract-words';

type Typed = Record<keyof Usual, string>;
const shown = (u: Usual): Typed => Object.fromEntries(Object.entries(u).map(([k, v]) => [k, v == null ? '' : String(v).replace('.', ',')])) as Typed;

/** T456 (docs/modules/platform/deux-entreprises.md DE2): « Conditions habituelles », under the rates, of the page Entreprise. */
@Component({
  selector: 'app-usual-conditions',
  imports: [ButtonComponent, ErrorComponent, FieldComponent, LoadingComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire ces réglages." (retry)="load()" /> }
    @else if (typed(); as t) {
      <section aria-labelledby="ps-usual">
        <h2 id="ps-usual">Conditions habituelles</h2>
        <p>Proposées sur chaque nouveau contrat et à l'import Excel. Vous les changez contrat par contrat ; un contrat déjà écrit ne bouge pas.</p>
        <div class="grid">
          <hydra-field label="Sous-traitant : vos prix sont" for="ps-basis"><select #a id="ps-basis" class="hy-input" (change)="set('subBasis', a.value)">@for (b of bases; track b) { <option [value]="b" [selected]="b === t.subBasis">{{ b }}</option> }</select></hydra-field>
          <hydra-field label="Sous-traitant : retenue de garantie (%)" for="ps-retention"><input #b id="ps-retention" class="hy-input" inputmode="decimal" [value]="t.subRetention" (input)="set('subRetention', b.value)" /></hydra-field>
          <hydra-field label="Sous-traitant : avance au plus (%)" for="ps-cap"><input #c id="ps-cap" class="hy-input" inputmode="decimal" [value]="t.subAdvanceCap" (input)="set('subAdvanceCap', c.value)" /></hydra-field>
          <hydra-field label="Retenue rendue après la réception (jours)" for="ps-days" [optional]="true"><input #d id="ps-days" class="hy-input" inputmode="numeric" [value]="t.subBackDays" (input)="set('subBackDays', d.value)" /></hydra-field>
          <hydra-field label="Ce que vous lui fournissez" for="ps-supply"><select #e id="ps-supply" class="hy-input" (change)="set('subSupply', e.value)">@for (r of rules; track r.value) { <option [value]="r.value" [selected]="r.value === t.subSupply">{{ r.label }}</option> }</select></hydra-field>
          <hydra-field label="Client : retenue de garantie (%)" for="ps-market"><input #f id="ps-market" class="hy-input" inputmode="decimal" [value]="t.marketRetention" (input)="set('marketRetention', f.value)" /></hydra-field>
          <hydra-field label="Client : retenue calculée sur" for="ps-base"><select #g id="ps-base" class="hy-input" (change)="set('marketBase', g.value)">@for (b of bases; track b) { <option [value]="b" [selected]="b === t.marketBase">{{ b }}</option> }</select></hydra-field>
        </div>
        <div><hydra-button kind="main" icon="ok" label="Enregistrer" [busy]="busy()" [disabled]="!changed()" why="Changez une valeur pour enregistrer." (press)="save()" /></div>
      </section>
    } @else { <hydra-loading shape="small" /> }
  `,
  styles: `
    :host, section { display: grid; gap: var(--hy-4); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    p { margin: 0; color: var(--hy-ink-2); max-width: 70ch; }
    .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(260px, 100%), 1fr)); gap: var(--hy-4); align-items: end; }
  `,
})
export class UsualConditionsComponent {
  private readonly api = inject(PaperSettingsService);
  private readonly msgs = inject(MessageService);
  protected readonly bases = ['HT', 'TTC'];
  protected readonly rules = SUPPLY_RULES;
  protected readonly typed = signal<Typed | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  private readonly saved = signal('');
  protected readonly changed = computed(() => JSON.stringify(this.typed()) !== this.saved());

  constructor() { this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.api.usual().subscribe({ next: u => this.show(u), error: () => this.failed.set(true) });
  }

  protected set(key: keyof Usual, value: string): void { this.typed.update(t => ({ ...t!, [key]: value })); }

  protected save(): void {
    const t = this.typed()!, n = (k: keyof Usual) => readNumber(t[k]);
    const body = { ...t, subRetention: n('subRetention'), subAdvanceCap: n('subAdvanceCap'), marketRetention: n('marketRetention'), subBackDays: t.subBackDays.trim() ? n('subBackDays') : null } as unknown as Usual;
    if (t.subBackDays.trim() && !Number.isInteger(body.subBackDays)) return this.fail('Les jours : un nombre entier.');
    this.busy.set(true);
    this.api.saveUsual(body).subscribe({
      next: u => { this.busy.set(false); this.show(u); this.msgs.add({ severity: 'success', summary: 'Conditions habituelles enregistrées' }); },
      error: e => { this.busy.set(false); this.fail(serverMessage(e, 'Réessayez.')); },
    });
  }

  private show(u: Usual): void { const t = shown(u); this.typed.set(t); this.saved.set(JSON.stringify(t)); }
  private fail(detail: string): void { this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail, life: 10000 }); }
}
