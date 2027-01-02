import { ChangeDetectionStrategy, Component, computed, inject, signal, viewChild } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { ControlMode, ControlPage, ControlPass, ControlService, ControlSetting, ListItem, ListKind, StepNature } from '@app/core/services/control.service';
import { PhonePictureComponent, STEP_PICTURES } from '@app/shared/phone-picture.component';
import { dateText } from '@app/shared/forms/date-text';
import { ControlSetsComponent } from './control-sets.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const GROUPS = [{ key: 'BILL', label: 'Avant de facturer le client' }, { key: 'SUB', label: 'Avant de valider le travail d\'un sous-traitant' }, { key: 'ORDER', label: 'Commande et réception du matériel' },
  { key: 'INVOICE', label: 'Avant de valider une facture fournisseur' }, { key: 'PAY', label: 'Avant d\'envoyer un paiement' }, { key: 'SITE', label: 'Avant d\'accepter une saisie du chantier' },
  { key: 'MONTH', label: 'Avant de clôturer le mois' }, { key: 'WATCH', label: 'Avant que ça bloque (Accueil)' }] as const;
const MODES: { value: ControlMode; label: string }[] = [{ value: 'OFF', label: 'Ne rien dire' }, { value: 'WARN', label: 'Prévenir' }, { value: 'REASON', label: 'Demander un motif' }, { value: 'SECOND', label: 'Demander une deuxième personne' }, { value: 'BLOCK', label: 'Bloquer' }];
const LISTS: { key: ListKind; label: string; help: string; add: string }[] = [
  { key: 'TEST', label: 'Essais', help: 'HYDRA propose un essai quand un de ses mots est dans le nom de l\'article (séparez-les par une virgule). Une personne confirme toujours.', add: 'Ajouter un essai' },
  { key: 'CLAUSE', label: 'Clauses d\'un contrat de sous-traitance', help: 'Cochées sur chaque contrat quand vous les avez vues dans le papier signé.', add: 'Ajouter une clause' },
  { key: 'LOSS_CAUSE', label: 'Causes d\'une perte de matériel', help: 'Le magasinier en choisit une quand du matériel est cassé, volé ou introuvable.', add: 'Ajouter une cause' },
  { key: 'EXTRA_CAUSE', label: 'Causes d\'un travail en plus', help: 'Le chef de chantier en choisit une quand il note un travail qui n\'est pas dans le marché.', add: 'Ajouter une cause' },
  { key: 'WEEK_CAUSE', label: 'Causes d\'un travail pas fait', help: 'Demandées dans « La semaine » quand un travail promis n\'est pas fait, ou en partie.', add: 'Ajouter une cause' },
  { key: 'LINE_STEP', label: 'Étapes d\'une ligne', help: 'Dans l\'ordre du travail. Dire une étape faite dit aussi les travaux d\'avant, jamais les essais. Une étape arrêtée garde ce qui est déjà noté.', add: 'Ajouter une étape' },
  { key: 'TANK_STEP', label: 'Étapes d\'un réservoir', help: 'Sur le téléphone, pour un réservoir sans plan ou un travail qui n\'est pas sur un morceau. Un morceau garde ferraillage, coffrage, béton, fini.', add: 'Ajouter une étape' },
  { key: 'STATION_STEP', label: 'Étapes d\'une station', help: 'Sur le téléphone, quand le chantier choisit « Station ».', add: 'Ajouter une étape' },
  { key: 'OTHER_STEP', label: 'Étapes d\'un autre ouvrage', help: 'Sur le téléphone, quand le chantier choisit « Autre ouvrage » : forage, clôture, ouvrage annexe…', add: 'Ajouter une étape' },
  { key: 'JUMP_REASON', label: 'Raisons de sauter un morceau', help: 'Proposées quand le chantier laisse un trou dans une ligne et continue plus loin.', add: 'Ajouter une raison' },
  { key: 'PROBLEM_KIND', label: 'Sortes de problème', help: 'La même liste partout : signalements, carte, messages vocaux et téléphone. Un ancien signalement garde son mot. Elles servent à compter ce qui revient.', add: 'Ajouter une sorte' },
  { key: 'SPECIAL_KIND', label: 'Endroits difficiles d\'une ligne', help: 'À droite, ce qu\'il faut préparer avant d\'y arriver, séparé par des virgules. HYDRA le propose, vous corrigez sur chaque ligne.', add: 'Ajouter un endroit' },
  { key: 'BRAND_REASON', label: 'Raisons d\'une marque imposée', help: 'Demandées quand la marque fait partie d\'un article : un autre fournisseur ne peut pas la remplacer.', add: 'Ajouter une raison' },
];
const NATURES: { value: StepNature; label: string }[] = [{ value: 'WORK', label: 'Travail' }, { value: 'PROOF', label: 'Essai : jamais déduit' }, { value: 'COVER', label: 'Couvre le reste' }];
const SIZE = 10;

/** docs/modules/platform/controles.md: « Contrôles » of the page Entreprise: what HYDRA does before a bill, a subcontractor's work or an order; the short lists; who went on and why. */
@Component({
  selector: 'app-controls',
  imports: [LoadingComponent, ButtonComponent, ControlSetsComponent, ErrorComponent, PhonePictureComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire les contrôles." (retry)="load()" /> }
    @else if (page(); as p) {
      <p class="hint">Pour chaque contrôle, dites ce que HYDRA fait. « À partir de » : en dessous de ce montant, HYDRA ne dit rien. Le changement compte dès la prochaine action.</p>
      <app-control-sets (chosen)="load()" />
      @for (g of groups; track g.key) {
        <section [attr.aria-label]="g.label">
          <h2>{{ g.label }}</h2>
          <ul>
            @for (c of of(g.key); track c.code) {
              <li class="control">
                <span class="what"><strong>{{ c.label }}</strong><small>{{ c.help }}</small>@if (c.advice) { <small class="advice">Conseillé : demander un motif, {{ c.advice }}</small> }@if (c.useless) { <small>« Pas utile » : {{ c.useless }} fois en 90 jours.</small> }</span>
                <label>Que fait HYDRA
                  <select #m class="hy-input" (change)="save(c, { mode: $any(m.value) })">@for (o of choices(c); track o.value) { <option [value]="o.value" [selected]="o.value === c.mode">{{ o.label }}</option> }</select></label>
                @if (c.hasAmount !== false) {
                  <label>À partir de (TND)
                    <input #f class="hy-input num" inputmode="decimal" [value]="text(c.fromAmount)" [disabled]="c.mode === 'OFF'" (change)="save(c, { fromAmount: number(f.value) })" /></label>
                }
                @if (c.limitLabel) {
                  <label>{{ c.limitLabel }} ({{ c.limitUnit }})
                    <input #l class="hy-input num" inputmode="decimal" [value]="text(c.limit ?? 0)" [disabled]="c.mode === 'OFF'" (change)="save(c, { limit: number(l.value) })" /></label>
                }
              </li>
            }
          </ul>
        </section>
      }
      <section aria-label="Numéro des bons de commande">
        <h2>Numéro des bons de commande</h2>
        <div class="line">
          <label class="wide">Modèle <input #n class="hy-input" maxlength="60" [value]="p.orderNumber.pattern" list="number-models" (change)="writeNumber(n.value)" /></label>
          <span>Exemple : <strong>{{ p.orderNumber.example }}</strong></span>
        </div>
        <datalist id="number-models">@for (c of p.orderNumber.choices; track c) { <option [value]="c"></option> }</datalist>
        <p class="hint">Gardez {{ '{' }}ANNEE{{ '}' }} et {{ '{' }}NUMERO{{ '}' }}. Ajoutez {{ '{' }}CHANTIER{{ '}' }} pour le code du chantier. Le compteur reste unique pour toute l'entreprise ; les anciens numéros ne changent pas.</p>
      </section>
      @for (l of lists; track l.key) {
        <section [attr.aria-label]="l.label">
          <h2>{{ l.label }}</h2>
          <p class="hint">{{ l.help }}</p>
          <ul>
            @for (i of items(l.key); track i.id; let top = $first) {
              <li class="item" [class.off]="i.stopped">
                <input #a class="hy-input" maxlength="80" [attr.aria-label]="'Nom, ' + i.label" [value]="i.label" (change)="saveItem(l.key, { ...i, label: a.value })" />
                @if (l.key === 'TEST' || l.key === 'SPECIAL_KIND') {
                  <input #w class="hy-input" maxlength="300" [attr.aria-label]="'Mots, ' + i.label" [placeholder]="l.key === 'TEST' ? 'Mots de l\\'article' : 'À préparer'" [value]="i.words ?? ''" (change)="saveItem(l.key, { ...i, words: w.value })" />
                }
                @if (l.key === 'LINE_STEP') {
                  <select #k class="hy-input nature" [attr.aria-label]="'Nature, ' + i.label" (change)="saveItem(l.key, { ...i, nature: $any(k.value) })">@for (o of natures; track o.value) { <option [value]="o.value" [selected]="o.value === i.nature">{{ o.label }}</option> }</select>
                }
                @if (l.key.endsWith('_STEP')) {
                  <app-phone-picture [label]="'Image sur le téléphone, ' + i.label" [words]="pictures" [byRule]="i.byRule ?? 'work'" [chosen]="i.picture ?? null" (picked)="saveItem(l.key, { ...i, picture: $event })" />
                  @if (!top) { <hydra-button kind="quiet" icon="up" label="Monter" (press)="raise(l.key, i)" /> }
                }
                @if (i.stopped) { <hydra-status tone="off" label="Retiré" /> }
                <hydra-button kind="quiet" [icon]="i.stopped ? 'redo' : 'remove'" [label]="i.stopped ? 'Remettre' : 'Retirer'" (press)="saveItem(l.key, { ...i, stopped: !i.stopped })" />
              </li>
            }
          </ul>
          <div class="line"><label class="wide">{{ l.add }} <input #x class="hy-input" maxlength="80" /></label><hydra-button icon="add" label="Ajouter" (press)="add(l.key, x)" /></div>
        </section>
      }
      <section aria-label="Passés outre">
        <h2>Qui a continué malgré un contrôle</h2>
        @if (passes(); as k) {
          @if (!k.items.length) { <p class="hint">Personne pour l'instant.</p> }
          <ul>
            @for (r of k.items; track r.id) {
              <li class="pass"><span class="what"><strong>{{ r.label }}</strong><small>{{ r.message }}</small></span>
                <span>{{ r.reason ? '« ' + r.reason + ' »' : 'Sans motif (prévenu)' }}<small>{{ r.by }} · {{ day(r.at.slice(0, 10)) }}{{ r.project ? ' · ' + r.project : '' }}</small></span></li>
            }
          </ul>
          @if (k.total > (at() + 1) * size || at()) {
            <div class="line"><hydra-button label="Plus récents" [disabled]="!at()" why="Vous voyez les plus récents." (press)="turn(-1)" /><span>{{ at() * size + 1 }} à {{ min(k.total, (at() + 1) * size) }} sur {{ k.total }}</span>
              <hydra-button label="Plus anciens" [disabled]="k.total <= (at() + 1) * size" why="Vous voyez les plus anciens." (press)="turn(1)" /></div>
          }
        }
      </section>
    } @else { <hydra-loading shape="small" /> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-5); max-width: 980px; }
    section { display: grid; gap: var(--hy-2); }
    h2, p, ul { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    ul { display: grid; gap: var(--hy-2); padding: 0; list-style: none; }
    li { padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    .control { display: grid; grid-template-columns: minmax(0, 1fr) 190px 130px 170px; gap: var(--hy-3); align-items: end; }
    .pass { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: var(--hy-3); }
    .item { display: flex; flex-wrap: wrap; gap: var(--hy-2); align-items: center; padding: var(--hy-2) var(--hy-3); }
    .item input { flex: 1 1 200px; }
    .item .nature { flex: 0 1 200px; }
    .item app-phone-picture { flex: 0 1 260px; }
    .item.off { background: var(--hy-ground); }
    .what { align-self: center; }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; }
    label { display: grid; gap: var(--hy-1); color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 600; }
    small.advice { color: var(--hy-ink); font-weight: 600; }
    .num { text-align: end; font-variant-numeric: tabular-nums; }
    .line { display: flex; flex-wrap: wrap; gap: var(--hy-3); align-items: end; }
    .line > span { align-self: center; }
    .wide { flex: 0 1 380px; }
    .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    @media (max-width: 900px) { .control { grid-template-columns: repeat(2, minmax(0, 1fr)); } .control .what { grid-column: 1 / -1; } .pass { grid-template-columns: minmax(0, 1fr); } }
    @media (max-width: 480px) { .control { grid-template-columns: minmax(0, 1fr); } }
  `,
})
export class ControlsComponent {
  private readonly api = inject(ControlService);
  private readonly msgs = inject(MessageService);
  private readonly sets = viewChild(ControlSetsComponent);
  protected readonly groups = GROUPS;
  protected readonly lists = LISTS;
  protected readonly natures = NATURES;
  protected readonly pictures = STEP_PICTURES;
  protected readonly size = SIZE;
  protected readonly min = Math.min;
  protected readonly day = dateText;
  protected readonly page = signal<ControlPage | null>(null);
  protected readonly passes = signal<{ items: ControlPass[]; total: number } | null>(null);
  protected readonly at = signal(0);
  protected readonly failed = signal(false);
  private readonly byGroup = computed(() => Object.fromEntries(GROUPS.map(g => [g.key, (this.page()?.controls ?? []).filter(c => c.group === g.key)])));

  constructor() { this.load(); this.turn(0); }

  protected of(group: string): ControlSetting[] { return this.byGroup()[group] ?? []; }
  /** A question for the company's adviser never stops anybody: only two choices. */
  protected choices(c: ControlSetting) { return c.warnOnly ? MODES.slice(0, 2) : c.neverBlocks ? MODES.slice(0, 3) : c.maySecond ? MODES : MODES.filter(m => m.value !== 'SECOND'); }
  protected items(list: ListKind): ListItem[] { const p = this.page(); return (list === 'TEST' ? p?.tests : list === 'CLAUSE' ? p?.clauses : list === 'LINE_STEP' ? p?.lineSteps : list === 'LOSS_CAUSE' ? p?.lossCauses : list === 'EXTRA_CAUSE' ? p?.extraCauses : list === 'WEEK_CAUSE' ? p?.weekCauses : list === 'JUMP_REASON' ? p?.jumpReasons : list === 'PROBLEM_KIND' ? p?.problemKinds : list === 'SPECIAL_KIND' ? p?.specialKinds : list === 'TANK_STEP' ? p?.tankSteps : list === 'STATION_STEP' ? p?.stationSteps : list === 'OTHER_STEP' ? p?.otherSteps : p?.brandReasons) ?? []; }
  protected text(v: number): string { return String(v).replace('.', ','); }
  protected number(s: string): number { return Number(s.replace(/\s/g, '').replace(',', '.')); }

  protected load(): void {
    this.failed.set(false);
    this.api.page().subscribe({ next: p => this.page.set(p), error: () => this.failed.set(true) });
  }

  protected turn(step: number): void {
    this.at.update(n => n + step);
    this.api.passes(this.at(), SIZE).subscribe({ next: p => this.passes.set(p), error: () => this.passes.set({ items: [], total: 0 }) });
  }

  protected save(c: ControlSetting, change: Partial<Pick<ControlSetting, 'mode' | 'fromAmount' | 'limit'>>): void {
    const next = { mode: c.mode, fromAmount: c.fromAmount, limit: c.limit, ...change };
    if (Number.isNaN(next.fromAmount) || Number.isNaN(next.limit ?? 0)) return this.fail('Écrivez un nombre.');
    this.api.change(c.code, next).subscribe({ next: () => this.done(c.label), error: e => this.fail(serverMessage(e, 'Réessayez.')) });
  }

  protected writeNumber(pattern: string): void {
    this.api.orderNumber(pattern).subscribe({ next: () => this.done('Numéro des bons de commande'), error: e => this.fail(serverMessage(e, 'Réessayez.')) });
  }

  protected add(list: ListKind, box: HTMLInputElement): void {
    this.api.addItem(list, box.value, null).subscribe({ next: () => { this.done(box.value.trim()); box.value = ''; }, error: e => this.fail(serverMessage(e, 'Réessayez.')) });
  }

  protected saveItem(list: ListKind, item: ListItem): void {
    this.api.changeItem(list, item).subscribe({ next: () => this.done(item.label), error: e => this.fail(serverMessage(e, 'Réessayez.')) });
  }

  protected raise(list: ListKind, item: ListItem): void { this.api.raiseItem(list, item.id).subscribe({ next: () => this.done(item.label), error: e => this.fail(serverMessage(e, 'Réessayez.')) }); }

  private done(what: string): void {
    this.msgs.add({ severity: 'success', summary: 'Enregistré', detail: what });
    this.load();
    this.sets()?.load();
  }

  /** The page is read again, so the box shows what is really stored. */
  private fail(detail: string): void {
    this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail, life: 10000 });
    this.page.set(null);
    this.load();
  }
}
