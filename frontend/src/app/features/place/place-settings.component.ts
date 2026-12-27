import { ChangeDetectionStrategy, Component, DestroyRef, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { CoverRule, MapSetting, PlaceApi } from './place.api';
import { num } from './place-words';

const RULES: { value: CoverRule; label: string }[] = [{ value: 'OFF', label: 'Ne rien dire' }, { value: 'WARN', label: 'Prévenir' }, { value: 'REASON', label: 'Demander pourquoi' }];
const DAYS = [{ key: 'holeDays', label: 'Un trou se dit dans « Ce soir » après (jours)' }, { key: 'warnDays', label: 'Prévenir avant un endroit difficile (jours)' }, { key: 'warnMetres', label: 'Ou à cette distance, sans vitesse connue (m)' }, { key: 'stockDays', label: 'Prévenir quand il reste moins de stock (jours)' }] as const;

/** The strategy of the company for « Avancement »: the gérant changes it, HYDRA keeps no rule of its own. The lists are in « Entreprise », « Contrôles ». */
@Component({
  selector: 'app-place-settings',
  imports: [ButtonComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-button kind="quiet" icon="settings" label="Règles de l'avancement" (press)="show()" />
    <hydra-panel title="Règles de l'avancement" [(open)]="open">
      <div class="form">
        <hydra-field label="Avant de couvrir sans essai ou sans photo" for="ps-cover" help="HYDRA n'arrête jamais le chantier : il prévient, ou il garde la raison."><select #c id="ps-cover" class="hy-input" (change)="cover.set($any(c.value))">@for (r of rules; track r.value) { <option [value]="r.value" [selected]="r.value === cover()">{{ r.label }}</option> }</select></hydra-field>
        @for (d of days; track d.key) { <hydra-field [label]="d.label" [for]="'ps-' + d.key"><input #x [id]="'ps-' + d.key" class="hy-input num" inputmode="numeric" [value]="numbers()[d.key]" (input)="write(d.key, x.value)" /></hydra-field> }
        <p>Les étapes, les sortes de problème, les raisons et les endroits difficiles se changent dans Entreprise, Contrôles.</p>
        <hydra-button icon="open" label="Ouvrir les listes" link="/entreprise" [params]="{ onglet: 'controles' }" />
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styleUrl: './place-form.scss',
})
export class PlaceSettingsComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly setting = input.required<MapSetting>();
  readonly saved = output<void>();
  protected readonly rules = RULES;
  protected readonly days = DAYS;
  protected readonly open = signal(false);
  protected readonly busy = signal(false);
  protected readonly cover = signal<CoverRule>('WARN');
  protected readonly numbers = signal<Record<(typeof DAYS)[number]['key'], string>>({ holeDays: '', warnDays: '', warnMetres: '', stockDays: '' });

  protected show(): void { const s = this.setting(); this.cover.set(s.coverRule); this.numbers.set({ holeDays: String(s.holeDays), warnDays: String(s.warnDays), warnMetres: String(s.warnMetres), stockDays: String(s.stockDays) }); this.open.set(true); }
  protected write(key: (typeof DAYS)[number]['key'], text: string): void { this.numbers.update(n => ({ ...n, [key]: text })); }
  protected save(): void {
    const n = DAYS.map(d => [d.key, num(this.numbers()[d.key])] as const);
    if (n.some(([, v]) => v === null || Number.isNaN(v) || !Number.isInteger(v))) { this.msgs.add({ severity: 'warn', summary: 'Écrivez un nombre entier, comme 10.' }); return; }
    this.busy.set(true);
    this.api.settings({ coverRule: this.cover(), ...Object.fromEntries(n) }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Règles enregistrées' }); this.saved.emit(); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est enregistré. Réessayez.') }); },
    });
  }
}
