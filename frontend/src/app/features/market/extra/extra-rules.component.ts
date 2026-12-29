import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { typed } from '../delay/delay-words';
import { ExtraApi, ExtraSettings } from './extra.api';

/** T122: what the company asks for a work in addition. The causes are with the other lists, in « Entreprise ». */
@Component({
  selector: 'app-extra-rules',
  imports: [ButtonComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Règles des travaux en plus" [(open)]="open" [dirty]="dirty()">
      <div class="form">
        <hydra-field label="Jours pour demander au client" for="er-days" help="Comptés depuis le jour du travail. Après, la ligne est en retard. Vérifiez le délai de vos marchés." [error]="ok() ? '' : 'Un nombre de jours entre 0 et 365.'">
          <input #d id="er-days" class="hy-input" inputmode="numeric" [value]="days()" (input)="days.set(d.value); dirty.set(true)" /></hydra-field>
        <label class="check"><input #p type="checkbox" [checked]="photo()" (change)="photo.set(p.checked); dirty.set(true)" /> <span>Une photo est obligatoire<small>Sans elle, le chef de chantier ne peut pas enregistrer.</small></span></label>
        <hydra-button link="/entreprise" [params]="{ onglet: 'controles' }" icon="settings" label="Causes : Entreprise, « Contrôles »" />
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer" [disabled]="!ok()" why="Écrivez un nombre de jours, 365 au plus." [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); justify-items: start; }
    .check { display: flex; gap: var(--hy-2); align-items: flex-start; min-height: var(--hy-touch); font-weight: 600; }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; }
  `,
})
export class ExtraRulesComponent {
  readonly saved = output<void>();
  private readonly api = inject(ExtraApi);
  private readonly msgs = inject(MessageService);
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly days = signal('');
  protected readonly photo = signal(true);
  protected readonly ok = computed(() => { const v = typed(this.days(), 365); return v !== null && !Number.isNaN(v); });

  show(s: ExtraSettings): void { this.days.set(String(s.askDays)); this.photo.set(s.needPhoto); this.dirty.set(false); this.open.set(true); }

  protected save(): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.api.saveSettings({ askDays: typed(this.days(), 365)!, needPhoto: this.photo() }).subscribe({
      next: () => { this.busy.set(false); this.dirty.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Règles enregistrées' }); this.saved.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez dans un instant.') }); },
    });
  }
}
