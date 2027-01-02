import { ChangeDetectionStrategy, Component, computed, effect, inject, input, model, output, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Party, PartyCandidate, PartyType } from '@app/core/models/cash.model';
import { PartyService } from '@app/core/services/party.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';

const TYPES: ChoiceOption[] = [
  { value: 'SUPPLIER', label: 'Fournisseur', icon: 'buy' }, { value: 'SUB', label: 'Sous-traitant', icon: 'work' }, { value: 'OTHER', label: 'Autre', icon: 'person' },
];

/** T75: « Nouveau tiers » in a panel. F4 (CEN-05): HYDRA looks for the same company first, and says it before creating a second one. */
@Component({
  selector: 'app-party-create',
  imports: [ButtonComponent, ChoiceComponent, FieldComponent, FormsModule, IconComponent, PanelComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Nouveau tiers" [(open)]="open" [dirty]="!!(name() || phone() || taxId())">
      <div class="form">
        <hydra-field label="Nom" for="pc-name" [error]="missing() ? 'Écrivez le nom.' : ''">
          <input id="pc-name" class="hy-input" [ngModel]="name()" (ngModelChange)="name.set($event); found.set([]); missing.set(false)" [attr.aria-invalid]="missing() || null" autocomplete="off" />
        </hydra-field>
        <div class="group"><strong>C'est un…</strong><hydra-choice label="Type de tiers" [options]="types" [(value)]="type" /></div>
        <hydra-field label="Téléphone" for="pc-phone" [optional]="true"><input id="pc-phone" class="hy-input" type="tel" [(ngModel)]="phone" placeholder="+216" /></hydra-field>
        <hydra-field label="Matricule fiscal" for="pc-tax" [optional]="true">
          <input id="pc-tax" class="hy-input" [ngModel]="taxId()" (ngModelChange)="taxId.set($event); found.set([])" placeholder="1234567/A/B/M/000" autocomplete="off" />
        </hydra-field>
        @if (found().length) {
          <section role="alert">
            <h3><hydra-icon name="late" /> Ce tiers existe peut-être déjà</h3>
            @for (c of found(); track c.id) {
              <p><span><strong>{{ c.name }}</strong> <small>{{ c.reason }}{{ c.taxId ? ' · ' + c.taxId : '' }}</small></span>
                <a [routerLink]="'/tresorerie/parties/' + c.id" (click)="open.set(false)">Ouvrir ce tiers</a></p>
            }
            @if (sameTaxId()) { <p>Ce matricule fiscal appartient déjà à un tiers : impossible de le créer une deuxième fois.</p> }
            @else {
              <hydra-field label="Motif pour créer quand même" for="pc-why"><input id="pc-why" class="hy-input" [(ngModel)]="why" placeholder="Deux sociétés différentes au même nom" /></hydra-field>
            }
          </section>
        }
      </div>
      <div foot>
        <hydra-button [label]="found().length ? 'Créer quand même' : 'Créer'" icon="approve" kind="main" [busy]="busy()" [disabled]="found().length > 0 && (sameTaxId() || !why().trim())" [why]="sameTaxId() ? 'Prenez le tiers déjà enregistré.' : 'Écrivez le motif.'" (press)="save()" />
      </div>
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-5); }
    .group, section { display: grid; gap: var(--hy-2); }
    section { padding: var(--hy-4); border-radius: var(--hy-r-l); background: var(--hy-wait-soft); }
    h3 { margin: 0; color: var(--hy-wait); font-size: var(--hy-text); }
    p { display: flex; flex-wrap: wrap; justify-content: space-between; gap: var(--hy-2); margin: 0; }
    small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    a { color: var(--hy-brand-strong); font-weight: 600; }
  `,
})
export class PartyCreateComponent {
  private readonly parties = inject(PartyService);
  private readonly msgs = inject(MessageService);
  readonly open = model(false);
  /** The words already typed somewhere else. */
  readonly named = input('');
  readonly created = output<Party>();

  protected readonly types = TYPES;
  protected readonly name = signal('');
  protected readonly type = signal('SUPPLIER');
  protected readonly phone = signal('');
  protected readonly taxId = signal('');
  protected readonly why = signal('');
  protected readonly found = signal<PartyCandidate[]>([]);
  protected readonly missing = signal(false);
  protected readonly busy = signal(false);
  protected readonly sameTaxId = computed(() => this.found().some(c => c.reason === 'Même matricule fiscal'));

  constructor() {
    effect(() => {
      if (this.open()) untracked(() => { for (const s of [this.name, this.phone, this.taxId, this.why]) s.set(''); this.found.set([]); this.missing.set(false); this.type.set('SUPPLIER'); this.name.set(this.named()); });
    });
  }

  /** First press: look for the same company. Nothing similar: created at once. */
  protected save(): void {
    if (!this.name().trim()) { this.missing.set(true); return; }
    if (this.found().length) { this.create(this.why().trim()); return; }
    this.busy.set(true);
    this.parties.checkDuplicates(this.name().trim(), this.taxId().trim() || undefined).subscribe(list => {
      if (list.length) { this.busy.set(false); this.found.set(list); } else this.create();
    });
  }

  private create(forceReason?: string): void {
    this.busy.set(true);
    this.parties.createParty({ name: this.name().trim(), type: this.type() as PartyType, phone: this.phone().trim() || undefined, taxId: this.taxId().trim() || undefined, forceReason }).subscribe(p => {
      this.busy.set(false);
      if (!p) return;
      this.msgs.add({ severity: 'success', summary: 'Tiers créé', detail: p.name });
      this.open.set(false);
      this.created.emit(p);
    });
  }
}
