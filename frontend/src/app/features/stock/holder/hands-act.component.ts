import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { serverMessage } from '@app/core/services/bank.service';
import { num, qty, todayInTunis } from '@app/features/field/site-day-words';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PhotosComponent } from '@app/shared/forms/photos.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { ActKind, Hands, HandsApi, HandsRow } from './hands.api';

const WHY: { value: ActKind; label: string; help: string }[] = [
  { value: 'OFFCUT', label: 'Chutes', help: 'Des bouts qui ne servent plus. Rien n\'est retenu.' },
  { value: 'LOSS', label: 'Perdu ou cassé, pour nous', help: 'Notre entreprise prend la perte. Rien n\'est retenu.' },
  { value: 'OWED', label: 'À sa charge', help: 'La ligne attend sur son compte : une personne décide si elle se retient. HYDRA ne retient rien seul.' },
];

/** T144 (EM3, EM4): « Reprendre » and « Expliquer », the two acts on the material of a subcontractor. The server checks what he has. */
@Component({
  selector: 'app-hands-act',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, IconComponent, PanelComponent, PhotosComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="back() ? 'Reprendre du matériel' : 'Expliquer un écart'" [(open)]="open" [dirty]="!!quantity() || !!reason()">
      @if (row(); as r) {
        <div class="form">
          <p><strong>{{ r.item }}</strong><br />{{ max() }}</p>
          @if (!back()) {
            <fieldset><legend>Qu'est-il devenu ?</legend>
              @for (w of whys; track w.value) {
                <label class="why"><input type="radio" name="ha-kind" [checked]="kind() === w.value" (change)="kind.set(w.value)" /><span>{{ w.label }}<small>{{ w.help }}</small></span></label>
              }
            </fieldset>
          }
          <div class="two">
            <hydra-field [label]="'Quantité (' + r.unit + ')'" for="ha-qty"><input #q id="ha-qty" class="hy-input" inputmode="decimal" [value]="quantity()" (input)="quantity.set(q.value)" /></hydra-field>
            <hydra-field label="Jour" for="ha-day"><hydra-date-input inputId="ha-day" [value]="day()" (valueChange)="day.set($event)" /></hydra-field>
          </div>
          @if (back()) {
            <hydra-field label="Revient à" for="ha-store">
              <select #s id="ha-store" class="hy-input" (change)="store.set(s.value)">
                @if (!store()) { <option value="">Choisir…</option> }
                @for (p of hands().stores; track p.id) { <option [value]="p.id" [selected]="p.id === store()">{{ p.name }}</option> }
              </select>
            </hydra-field>
          }
          <hydra-field [label]="back() ? 'Note' : 'Explication'" for="ha-why" [optional]="back()"><input #w id="ha-why" class="hy-input" maxlength="300" [value]="reason()" (input)="reason.set(w.value)" /></hydra-field>
          <hydra-photos label="Photo" hint="facultative" [max]="1" [(files)]="files" />
          @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
        </div>
      }
      <hydra-button foot kind="main" icon="ok" [label]="back() ? 'Enregistrer le retour' : 'Enregistrer l\\'explication'" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    p { margin: 0; }
    .two { display: grid; grid-template-columns: minmax(0, 1fr) 160px; gap: var(--hy-3); align-items: start; }
    fieldset { display: grid; gap: var(--hy-2); margin: 0; padding: 0; border: 0; }
    legend { padding: 0 0 var(--hy-2); font-weight: 600; }
    .why { display: flex; gap: var(--hy-3); align-items: flex-start; min-height: var(--hy-touch); padding: var(--hy-2) var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); font-weight: 600; cursor: pointer; }
    .why input { width: 20px; height: 20px; margin: 2px 0 0; accent-color: var(--hy-brand); }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 500; }
    .bad { display: flex; gap: var(--hy-2); color: var(--hy-bad); font-weight: 600; }
    @media (max-width: 420px) { .two { grid-template-columns: 1fr; } }
  `,
})
export class HandsActComponent {
  readonly hands = input.required<Hands>();
  readonly saved = output<void>();
  private readonly api = inject(HandsApi);
  private id = '';
  protected readonly whys = WHY;
  protected readonly open = signal(false);
  protected readonly row = signal<HandsRow | null>(null);
  protected readonly kind = signal<ActKind>('RETURN');
  protected readonly quantity = signal('');
  protected readonly day = signal('');
  protected readonly store = signal('');
  protected readonly reason = signal('');
  protected readonly files = signal<File[]>([]);
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  protected readonly back = computed(() => this.kind() === 'RETURN');
  private readonly limit = computed(() => {
    const r = this.row(), has = r ? r.received - r.returned - r.explained : 0;
    return !this.back() && r?.toExplain != null ? r.toExplain : has;
  });
  protected readonly max = computed(() => this.back() ? `À son nom : ${qty(this.limit())} ${this.row()?.unit}` : `À expliquer : ${qty(this.limit())} ${this.row()?.unit}`);

  show(r: HandsRow, back: boolean): void {
    this.id = crypto.randomUUID();
    this.row.set(r);
    this.kind.set(back ? 'RETURN' : 'OFFCUT');
    this.day.set(todayInTunis());
    this.quantity.set(back ? '' : qty(this.limit()));
    this.store.set(this.hands().stores.length === 1 ? this.hands().stores[0].id : '');
    this.reason.set('');
    this.files.set([]);
    this.problem.set('');
    this.open.set(true);
  }

  protected save(): void {
    const n = num(this.quantity()), why = this.reason().trim();
    const wrong = n == null || Number.isNaN(n) || n <= 0 ? 'Écrivez la quantité.' : n > this.limit() ? `Pas plus de ${qty(this.limit())} ${this.row()!.unit}.`
      : this.back() && !this.store() ? 'Dites dans quel dépôt il revient.' : !this.back() && why.length < 3 ? 'Écrivez l\'explication : elle reste sur son compte.' : '';
    this.problem.set(wrong);
    if (wrong || this.busy()) return;
    this.busy.set(true);
    this.api.act(this.hands().id, { id: this.id, itemId: this.row()!.itemId, kind: this.kind(), quantity: n!, day: this.day(), toLocationId: this.back() ? this.store() : null, reason: why || null }, this.files()[0]).subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.saved.emit(); },
      error: e => { this.busy.set(false); this.problem.set(serverMessage(e, 'Pas enregistré. Réessayez : ce ne sera pas compté deux fois.')); },
    });
  }
}
