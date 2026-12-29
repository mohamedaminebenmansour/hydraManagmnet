import { ChangeDetectionStrategy, Component, computed, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { concat, toArray } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { shown, typed } from '../delay/delay-words';
import { SiteTestApi, TestKind, TestOptions } from './site-test.api';

const BIG = 1_000_000_000, MAX = 8;
interface Draft { label: string; unit: string; min: string; max: string }

/** T123 (EC2, EC7): who must check, and for each test the measures, the limits of the company and the days of the laboratory. The kinds of test are in « Entreprise », « Contrôles ». */
@Component({
  selector: 'app-site-test-rules',
  imports: [ButtonComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Règles des essais du chantier" [(open)]="open" [dirty]="dirty()">
      <div class="form" (input)="dirty.set(true)">
        <label class="check"><input #p type="checkbox" [checked]="photo()" (change)="photo.set(p.checked)" /> <span>Une photo est obligatoire<small>L'appareil de mesure, l'échantillon ou le PV signé.</small></span></label>
        <label class="check"><input #c type="checkbox" [checked]="check()" (change)="check.set(c.checked)" /> <span>Une autre personne vérifie<small>Sans elle, un essai noté sur le chantier compte tout de suite comme PV.</small></span></label>
        <hydra-field label="Mesures de l'essai" for="sr-kind">
          <select id="sr-kind" class="hy-input" (change)="keep(); choose($any($event.target).value)">@for (k of kinds(); track k.id) { <option [value]="k.id" [selected]="k.id === kind()">{{ k.label }}</option> }</select>
        </hydra-field>
        <hydra-field label="Jours avant le résultat" for="sr-days" help="0 : connu sur le chantier. 28 pour un béton écrasé à 28 jours."><input #d id="sr-days" class="hy-input" inputmode="numeric" [value]="days()" (input)="days.set(d.value)" /></hydra-field>
        <p class="hint">HYDRA ne propose aucune limite : recopiez celles de votre cahier des charges. Une case vide ne contrôle rien.</p>
        @for (m of rows(); track $index; let i = $index) {
          <fieldset><legend>Mesure {{ i + 1 }}</legend>
            <hydra-field label="Nom" [for]="'sr-l' + i"><input #l [id]="'sr-l' + i" class="hy-input" maxlength="60" [value]="m.label" (input)="put(i, { label: l.value })" /></hydra-field>
            <div class="three">
              <hydra-field label="Unité" [for]="'sr-u' + i"><input #u [id]="'sr-u' + i" class="hy-input" maxlength="15" [value]="m.unit" (input)="put(i, { unit: u.value })" /></hydra-field>
              <hydra-field label="Minimum" [for]="'sr-a' + i"><input #a [id]="'sr-a' + i" class="hy-input" inputmode="decimal" [value]="m.min" (input)="put(i, { min: a.value })" /></hydra-field>
              <hydra-field label="Maximum" [for]="'sr-b' + i"><input #b [id]="'sr-b' + i" class="hy-input" inputmode="decimal" [value]="m.max" (input)="put(i, { max: b.value })" /></hydra-field>
            </div>
            <hydra-button kind="quiet" icon="remove" label="Retirer" (press)="drop(i)" />
          </fieldset>
        }
        @if (rows().length < max) { <hydra-button icon="add" label="Ajouter une mesure" (press)="add()" /> }
        <hydra-button link="/entreprise" [params]="{ onglet: 'controles' }" icon="settings" label="Liste des essais : Entreprise, « Contrôles »" />
        @if (problem()) { <p class="bad" role="alert">{{ problem() }}</p> }
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer" [disabled]="!!problem()" why="Corrigez la ligne en rouge." [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); justify-items: start; }
    hydra-field, fieldset { width: 100%; }
    .check { display: flex; gap: var(--hy-2); align-items: flex-start; min-height: var(--hy-touch); font-weight: 600; }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; }
    fieldset { display: grid; gap: var(--hy-3); margin: 0; padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); }
    .three { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: var(--hy-2); }
    p { margin: 0; }
    .hint { color: var(--hy-ink-2); }
    .bad { color: var(--hy-bad); font-weight: 600; }
  `,
})
export class SiteTestRulesComponent {
  readonly saved = output<void>();
  private readonly api = inject(SiteTestApi);
  private readonly msgs = inject(MessageService);
  /** What was typed for each test already seen in this panel. */
  private drafts = new Map<string, { days: string; rows: Draft[] }>();
  protected readonly max = MAX;
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly photo = signal(true);
  protected readonly check = signal(true);
  protected readonly kinds = signal<TestKind[]>([]);
  protected readonly kind = signal('');
  protected readonly days = signal('0');
  protected readonly rows = signal<Draft[]>([]);
  protected readonly problem = computed(() => {
    const d = typed(this.days(), 365);
    if (d === null || Number.isNaN(d)) return 'Un délai est un nombre de jours entre 0 et 365.';
    const names = this.rows().map(r => r.label.trim().toLowerCase());
    if (names.some(n => n.length < 2)) return 'Donnez un nom à chaque mesure.';
    if (new Set(names).size < names.length) return 'Deux mesures portent le même nom.';
    for (const r of this.rows()) {
      const a = typed(r.min, BIG, 3), b = typed(r.max, BIG, 3);
      if (Number.isNaN(a) || Number.isNaN(b)) return `« ${r.label} » : une limite est un nombre, 3 décimales au plus.`;
      if (a !== null && b !== null && a > b) return `« ${r.label} » : le minimum est plus grand que le maximum.`;
    }
    return '';
  });

  show(o: TestOptions): void {
    this.drafts = new Map();
    this.photo.set(o.settings.needPhoto);
    this.check.set(o.settings.needCheck);
    this.kinds.set(o.kinds);
    if (o.kinds.length) this.choose(o.kinds[0].id);
    this.dirty.set(false);
    this.open.set(true);
  }

  protected choose(id: string): void {
    const k = this.kinds().find(x => x.id === id)!, d = this.drafts.get(id);
    this.kind.set(id);
    this.days.set(d?.days ?? String(k.resultDays));
    this.rows.set(d?.rows ?? k.measures.map(m => ({ label: m.label, unit: m.unit ?? '', min: shown(m.min), max: shown(m.max) })));
  }
  protected keep(): void { if (this.kind()) this.drafts.set(this.kind(), { days: this.days(), rows: this.rows() }); }
  protected put(i: number, part: Partial<Draft>): void { this.rows.update(all => all.map((r, x) => x === i ? { ...r, ...part } : r)); }
  protected drop(i: number): void { this.rows.update(all => all.filter((_, x) => x !== i)); this.dirty.set(true); }
  protected add(): void { this.rows.update(all => [...all, { label: '', unit: '', min: '', max: '' }]); this.dirty.set(true); }

  protected save(): void {
    if (this.busy()) return;
    this.keep();
    this.busy.set(true);
    const kinds = [...this.drafts].map(([id, d]) => this.api.saveKind(id, typed(d.days, 365) ?? 0,
      d.rows.map(r => ({ id: null, label: r.label.trim(), unit: r.unit.trim() || null, min: typed(r.min, BIG, 3), max: typed(r.max, BIG, 3) }))));
    concat(this.api.saveSettings({ needPhoto: this.photo(), needCheck: this.check() }), ...kinds).pipe(toArray()).subscribe({
      next: () => { this.busy.set(false); this.dirty.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Règles enregistrées' }); this.saved.emit(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez dans un instant.') }); },
    });
  }
}
