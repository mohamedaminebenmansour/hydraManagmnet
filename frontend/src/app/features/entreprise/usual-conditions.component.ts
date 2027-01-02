import { ChangeDetectionStrategy, Component, computed, inject, signal, viewChildren } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { PaperSettingsService, Usual } from '@app/core/services/paper-settings.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { NumberInputComponent } from '@app/shared/forms/number-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { SUPPLY_RULES } from '@app/features/subcontract/subcontract-words';


/** T456 (docs/modules/platform/deux-entreprises.md DE2): « Conditions habituelles », under the rates, of the page Entreprise. */
@Component({
  selector: 'app-usual-conditions',
  imports: [ButtonComponent, ErrorComponent, FieldComponent, LoadingComponent, NumberInputComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire ces réglages." (retry)="load()" /> }
    @else if (typed(); as t) {
      <section aria-labelledby="ps-usual">
        <h2 id="ps-usual">Conditions habituelles</h2>
        <p>Proposées sur chaque nouveau contrat et à l'import Excel. Vous les changez contrat par contrat ; un contrat déjà écrit ne bouge pas.</p>
        <div class="grid">
          <hydra-field label="Sous-traitant : vos prix sont" for="ps-basis"><select #a id="ps-basis" class="hy-input" (change)="set('subBasis', a.value)">@for (b of bases; track b) { <option [value]="b" [selected]="b === t.subBasis">{{ b }}</option> }</select></hydra-field>
          <hydra-field label="Sous-traitant : retenue de garantie (%)" for="ps-retention"><hydra-number-input inputId="ps-retention" [decimals]="2" [value]="t.subRetention" (valueChange)="set('subRetention', $event)" /></hydra-field>
          <hydra-field label="Sous-traitant : avance au plus (%)" for="ps-cap"><hydra-number-input inputId="ps-cap" [decimals]="2" [value]="t.subAdvanceCap" (valueChange)="set('subAdvanceCap', $event)" /></hydra-field>
          <hydra-field label="Retenue rendue après la réception (jours)" for="ps-days" [optional]="true"><hydra-number-input inputId="ps-days" [decimals]="0" [value]="t.subBackDays" (valueChange)="set('subBackDays', $event)" /></hydra-field>
          <hydra-field label="Ce que vous lui fournissez" for="ps-supply"><select #e id="ps-supply" class="hy-input" (change)="set('subSupply', e.value)">@for (r of rules; track r.value) { <option [value]="r.value" [selected]="r.value === t.subSupply">{{ r.label }}</option> }</select></hydra-field>
          <hydra-field label="Client : retenue de garantie (%)" for="ps-market"><hydra-number-input inputId="ps-market" [decimals]="2" [value]="t.marketRetention" (valueChange)="set('marketRetention', $event)" /></hydra-field>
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
  private readonly boxes = viewChildren(NumberInputComponent);
  protected readonly bases = ['HT', 'TTC'];
  protected readonly rules = SUPPLY_RULES;
  protected readonly typed = signal<Usual | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  private readonly saved = signal('');
  protected readonly changed = computed(() => JSON.stringify(this.typed()) !== this.saved());

  constructor() { this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.api.usual().subscribe({ next: u => this.show(u), error: () => this.failed.set(true) });
  }

  protected set(key: keyof Usual, value: string | number | null): void { this.typed.update(t => ({ ...t!, [key]: value }) as Usual); }

  protected save(): void {
    if (this.boxes().some(b => b.wrong())) return this.fail('Corrigez le nombre en rouge.');
    this.busy.set(true);
    this.api.saveUsual(this.typed()!).subscribe({
      next: u => { this.busy.set(false); this.show(u); this.msgs.add({ severity: 'success', summary: 'Conditions habituelles enregistrées' }); },
      error: e => { this.busy.set(false); this.fail(serverMessage(e, 'Réessayez.')); },
    });
  }

  private show(u: Usual): void { this.typed.set(u); this.saved.set(JSON.stringify(u)); }
  private fail(detail: string): void { this.msgs.add({ severity: 'error', summary: 'Enregistrement impossible', detail, life: 10000 }); }
}
