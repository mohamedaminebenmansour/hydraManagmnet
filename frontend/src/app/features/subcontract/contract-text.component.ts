import { ChangeDetectionStrategy, Component, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { MessageService } from 'primeng/api';
import { PERM } from '@app/core/permissions';
import { AuthService } from '@app/core/auth.service';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { OneLang, TextApi, TextChoice, TextLang, TextPage } from './text.api';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** Where a person answers what a text still misses. at: a part of this tab, or a page. */
interface Place { at: string; says: string; link?: string; button: string }
const PLACES: { is: (hole: string) => boolean; place: Place }[] = [
  { is: h => h.endsWith(' société'), place: { at: '', link: '/entreprise', says: 'Votre société', button: 'Ouvrir la fiche' } },
  { is: h => h.endsWith(' sous-traitant'), place: { at: 'PARTY', says: 'Le sous-traitant', button: 'Ouvrir sa fiche' } },
  { is: h => h === 'garantie', place: { at: 'ct-guarantee', says: 'La garantie', button: 'Répondre' } },
  { is: h => h === 'qui apporte quoi', place: { at: 'ct-supply', says: 'Le matériel', button: 'Répondre' } },
  { is: () => true, place: { at: 'ct-facts', says: 'Le contrat', button: 'Répondre' } },
];
const LANGS: { key: TextLang; label: string }[] = [{ key: 'FR', label: 'Français' }, { key: 'AR', label: 'العربية' }, { key: 'BOTH', label: 'Les deux' }];

/**
 * T179 (docs/modules/subcontract/modele-de-contrat.md) « Avec quel texte ? »: a model of the company, filled with what HYDRA knows, as a paper to print and sign.
 * What nobody answered is said before, with the place to answer. After the signature the text is closed.
 */
@Component({
  selector: 'app-contract-text',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, FieldComponent, IconComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire le texte du contrat." (retry)="load()" /> }
    @else if (page(); as p) {
      <h2>Texte du contrat</h2>
      @if (p.made[0]; as m) {
        <div class="made">
          <p><hydra-status [tone]="p.draft ? 'wait' : 'ok'" [label]="p.draft ? 'Projet' : 'Copie'" /> {{ m.says }}</p>
          <a class="pdf" [href]="api.pdf(contract(), m.id)" target="_blank" rel="noopener"><hydra-icon name="pdf" /> Ouvrir le PDF</a>
        </div>
        @if (p.changed) { <p class="wait"><hydra-icon name="late" /> Une réponse, un prix ou un nom a changé depuis. Ce texte dit encore l'ancien : refaites-le avant de signer.</p> }
        <p class="hint">{{ next(p) }}</p>
        @if (p.made.length > 1) {
          <details><summary>{{ p.made.length === 2 ? '1 texte plus ancien' : p.made.length - 1 + ' textes plus anciens' }}</summary>
            <ul>@for (x of p.made.slice(1); track x.id) { <li><a [href]="api.pdf(contract(), x.id)" target="_blank" rel="noopener">Texte n° {{ x.number }}</a> {{ x.says }}</li> }</ul></details>
        }
      } @else if (p.signed) { <p class="hint">Ce contrat a été signé sans texte fait dans HYDRA.</p> }

      @if (p.canWrite && !p.signed) {
        @if (p.made.length && !again()) { <div><hydra-button icon="redo" label="Refaire le texte" (press)="again.set(true)" /></div> }
        @else if (chosen(); as c) {
          <div class="form">
            <hydra-field label="Avec quel texte ?" for="tx-model"><select #s id="tx-model" class="hy-input" (change)="model.set(s.value)">
              @for (x of p.choices; track x.id) { <option [value]="x.id" [selected]="x.id === c.id">{{ x.label }}</option> }</select></hydra-field>
            @if (c.starting) { <p class="wait"><hydra-icon name="info" /> Texte de départ HYDRA, à faire lire par votre avocat. Ces mots restent sur chaque page.</p> }
            <div class="langs" role="group" aria-label="Langue du contrat">
              @for (l of langs; track l.key) { <button type="button" [class.on]="lang() === l.key" [attr.aria-pressed]="lang() === l.key" [disabled]="l.key !== 'FR' && !c.arabic" (click)="lang.set(l.key)">{{ l.label }}</button> }
            </div>
            @if (lang() === 'BOTH') {
              <hydra-field label="Si les deux textes sont différents, lequel compte ?" for="tx-counts" help="Le contrat le dit sous son titre."><select #k id="tx-counts" class="hy-input" (change)="counts.set($any(k.value))">
                <option value="FR" [selected]="counts() === 'FR'">Le français</option><option value="AR" [selected]="counts() === 'AR'">L'arabe</option></select></hydra-field>
            }
            @if (todo().length) {
              <div class="holes"><strong>{{ c.holes.length === 1 ? 'Une réponse manque' : c.holes.length + ' réponses manquent' }}. Dans le papier, on lira « à compléter ».</strong>
                <ul>@for (t of todo(); track t.place.says) { <li><span>{{ t.place.says }} : {{ t.names }}</span>
                  @if (link(t.place); as href) { <hydra-button kind="quiet" icon="open" [label]="t.place.button" [link]="href" /> } @else if (t.place.at.startsWith('ct-')) { <hydra-button kind="quiet" icon="open" [label]="t.place.button" (press)="go(t.place.at)" /> }</li> }</ul></div>
            } @else { <p><hydra-status tone="ok" label="Toutes les réponses sont là" /></p> }
            @if (c.left.length) { <p class="hint">Pas dans le texte, parce que HYDRA n'a rien à y écrire : {{ c.left.join(', ').toLowerCase() }}.</p> }
            <hydra-field label="Conditions particulières" for="tx-extra" [optional]="true" help="Seulement pour ce contrat. Elles viennent à la fin."><textarea #x id="tx-extra" class="hy-input" rows="3" maxlength="4000" [value]="extra()" (input)="extra.set(x.value)"></textarea></hydra-field>
            @if (askReason()) { <hydra-field label="Pourquoi le faire avec des blancs ?" for="tx-why"><input #w id="tx-why" class="hy-input" maxlength="300" [value]="reason()" (input)="reason.set(w.value)" /></hydra-field> }
            <div class="acts"><hydra-button kind="main" icon="document" [label]="label(c)" [busy]="busy()" (press)="make(p, c)" />
              @if (p.made.length) { <hydra-button label="Garder l'ancien" (press)="again.set(false)" /> }</div>
          </div>
        } @else { <p class="hint">Aucun modèle proposé. Le gérant en écrit un : « Sous-traitants », puis « Modèles de contrat ».</p> }
      }
    } @else { <hydra-loading shape="small" /> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); max-width: 860px; }
    h2, p, ul { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    ul { display: grid; gap: var(--hy-1); padding: 0; list-style: none; }
    .form, .holes { display: grid; gap: var(--hy-3); }
    .made { display: flex; flex-wrap: wrap; gap: var(--hy-2) var(--hy-4); align-items: center; justify-content: space-between; }
    .hint { color: var(--hy-ink-2); }
    .wait { color: var(--hy-wait); font-weight: 600; }
    .holes { gap: var(--hy-1); padding: var(--hy-3); border-radius: var(--hy-r); color: var(--hy-wait); background: var(--hy-wait-soft); }
    .holes li { display: flex; flex-wrap: wrap; gap: 0 var(--hy-3); justify-content: space-between; align-items: center; }
    .holes span { flex: 1 1 220px; }
    a { color: var(--hy-brand); font-weight: 600; }
    .pdf { display: inline-flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); padding: 0 var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); text-decoration: none; }
    .langs, .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .langs button { min-height: var(--hy-touch); padding: 0 var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: inherit; cursor: pointer; }
    .langs .on { border-color: var(--hy-brand); color: var(--hy-brand); font-weight: 600; }
    .langs button:disabled { background: var(--hy-ground); border-color: var(--hy-line); color: var(--hy-ink-2); cursor: default; }
    summary { min-height: var(--hy-touch); display: flex; align-items: center; color: var(--hy-brand-strong); cursor: pointer; }
  `,
})
export class ContractTextComponent {
  readonly contract = input.required<string>();
  /** The subcontractor: his card has his number and his address. */
  readonly party = input.required<string>();
  /** Read again when the page is read again. */
  readonly mark = input<unknown>();
  protected readonly api = inject(TextApi);
  private readonly msgs = inject(MessageService);
  private readonly auth = inject(AuthService);
  protected readonly langs = LANGS;
  protected readonly page = signal<TextPage | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly again = signal(false);
  protected readonly model = signal('');
  protected readonly lang = signal<TextLang>('FR');
  protected readonly counts = signal<OneLang>('FR');
  protected readonly extra = signal('');
  protected readonly askReason = signal(false);
  protected readonly reason = signal('');
  /** The same key for the same text: a second press makes no second one. */
  private key = crypto.randomUUID();
  protected readonly chosen = computed(() => { const c = this.page()?.choices ?? []; return c.find(x => x.id === this.model()) ?? c[0]; });
  protected readonly todo = computed(() => {
    const by = new Map<Place, string[]>();
    for (const h of this.chosen()?.holes ?? []) {
      const p = PLACES.find(x => x.is(h))!.place;
      by.set(p, [...(by.get(p) ?? []), h === 'garantie' ? 'son montant, ou « pas nécessaire »' : h.replace(/ (société|sous-traitant)$/, '')]);
    }
    return [...by].map(([place, names]) => ({ place, names: names.join(', ') }));
  });

  constructor() { effect(() => { this.contract(); this.mark(); untracked(() => this.load()); }); }

  protected load(): void {
    this.failed.set(false);
    this.api.text(this.contract()).subscribe({ next: p => this.show(p, !this.page()), error: () => this.failed.set(true) });
  }

  /** What the person typed stays when the page is read again. */
  private show(p: TextPage, first: boolean): void {
    this.page.set(p);
    if (!first) return;
    this.lang.set(p.setting.lang);
    this.counts.set(p.setting.counts);
    this.extra.set(p.extra ?? '');
  }

  protected next(p: TextPage): string {
    if (!p.draft) return 'Le contrat signé est dans HYDRA. Ce texte ne change plus : un changement est un avenant.';
    if (p.signed) return 'Le contrat est signé. Ajoutez son scan plus bas : « Projet » part alors de chaque page.';
    return 'Ensuite : lisez-le, imprimez-le, faites-le signer par les deux, puis plus bas « Marquer signé » et ajoutez le scan. « Projet » reste sur chaque page jusque-là.';
  }

  protected label(c: TextChoice): string { return c.holes.length === 1 ? 'Faire le texte, avec 1 blanc' : c.holes.length ? `Faire le texte, avec ${c.holes.length} blancs` : 'Faire le texte à imprimer'; }
  /** A page of somebody else: no button, the words are enough. */
  protected link(p: Place): string { return p.link ? (this.auth.can(PERM.ORG_SETTINGS) ? p.link : '') : p.at === 'PARTY' && this.auth.can(PERM.CASH_READ) ? '/tresorerie/parties/' + this.party() : ''; }
  protected go(at: string): void { document.getElementById(at)?.scrollIntoView({ block: 'start', behavior: 'smooth' }); }

  protected make(p: TextPage, c: TextChoice): void {
    if (this.busy()) return;
    this.busy.set(true);
    const lang = c.arabic ? this.lang() : 'FR';
    this.api.make(this.contract(), { id: this.key, modelId: c.id, lang, counts: lang === 'BOTH' ? this.counts() : lang, extra: this.extra().trim() || null, last: p.made[0]?.number ?? 0, reason: this.reason().trim() || null }).subscribe({
      next: n => {
        this.key = crypto.randomUUID();
        this.busy.set(false); this.again.set(false); this.askReason.set(false); this.reason.set('');
        this.show(n, false);
        this.msgs.add({ severity: 'success', summary: 'Texte n° ' + n.made[0].number + ' fait', detail: 'Ouvrez le PDF et lisez-le.' });
      },
      error: e => {
        this.busy.set(false);
        if (e?.error?.code === 'CONTROL_REASON_NEEDED') this.askReason.set(true);
        this.msgs.add({ severity: 'error', summary: 'Texte non fait', detail: serverMessage(e, 'Réessayez.'), life: 10000 });
      },
    });
  }
}
