import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FolderDefault, FolderDefaultsPage, FolderDefaultsService, FolderRights } from '@app/core/services/folder-defaults.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

type Right = Exclude<keyof FolderRights, 'roleCode'>;
/** short: under the box, on a phone. */
const RIGHTS: { key: Right; label: string; short?: string }[] = [
  { key: 'canRead', label: 'Voir' }, { key: 'canUpload', label: 'Ajouter' }, { key: 'canDownload', label: 'Télécharger', short: 'Copier' }, { key: 'canApprove', label: 'Approuver' }, { key: 'canDelete', label: 'Supprimer' },
];
const OWNER = 'OWNER';

/** docs/modules/document/acces-dossiers.md: « Dossiers » of the page Entreprise. The company says once which role opens which folder; its chantiers follow. */
@Component({
  selector: 'app-folder-defaults',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire les accès aux dossiers." (retry)="load()" /> }
    @else if (page()) {
      <p class="hint">Dites quels rôles ouvrent chaque dossier. Le choix vaut pour vos chantiers d'aujourd'hui et pour les prochains.</p>
      @if (page()!.offer.length) {
        <section class="offer" aria-label="Accès proposés">
          <h2>HYDRA propose d'ouvrir ces dossiers</h2>
          <ul>@for (o of page()!.offer; track $index) { <li><strong>{{ o.role }}</strong> : voir{{ o.canUpload ? ', ajouter' : '' }} et télécharger dans « {{ o.folder }} »</li> }</ul>
          <p class="hint">Ces personnes en ont besoin pour leur travail. Le dossier des prix reste fermé. Rien ne change tant que vous n'avez pas accepté.</p>
          @if (page()!.mayAccept) {
            <div class="line"><hydra-button kind="main" icon="approve" label="Accepter" [busy]="busy()" (press)="answer(true)" />
              @if (!refused()) { <hydra-button label="Garder mes accès" [disabled]="busy()" (press)="answer(false)" /> } @else { <span class="hint">Vos accès sont gardés.</span> }</div>
          } @else { <p class="hint">Le gérant décide.</p> }
        </section>
      }
      <div class="split">
        <nav aria-label="Dossiers">
          @for (f of shown(); track f.code) {
            <button type="button" [class.sub]="f.parentCode" [attr.aria-current]="f.code === chosen()?.code || null" (click)="code.set(f.code)">
              <span>{{ f.name }}</span>
              @if (drafts()[f.code]) { <small>Pas encore enregistré</small> }
              @else if (f.source === 'COMPANY') { <small>Votre choix</small> }
              @else if (f.holdsPrices) { <small>Prix du client</small> }
            </button>
          }
        </nav>
        @if (chosen(); as f) {
          <section [attr.aria-label]="f.name">
            <div class="title"><h2>{{ f.name }}</h2>
              @switch (f.source) {
                @case ('COMPANY') { <hydra-status tone="ok" label="Votre choix" /> }
                @case ('PARENT') { <hydra-status tone="off" icon="folder" [label]="'Suit « ' + parentName(f) + ' »'" /> }
                @default { <hydra-status tone="info" label="Valeurs de HYDRA" /> }
              }
            </div>
            @if (f.holdsPrices) { <p class="hint">Le bordereau importé, avec les prix du client, est rangé ici. Le reste du dossier « {{ parentName(f) }} » garde ses propres accès.</p> }
            @if (f.source === 'PARENT' && !drafts()[f.code]) {
              <p>Les mêmes rôles que « {{ parentName(f) }} » ouvrent ce dossier.</p>
              @for (a of f.also; track a.roleCode) { <p><strong>{{ roleName(a.roleCode) }}</strong> aussi : voir{{ a.canUpload ? ', ajouter' : '' }} et télécharger.</p> }
              <div class="line"><hydra-button icon="rights" label="Choisir des accès à part" (press)="apart(f)" /></div>
            } @else {
              <div class="grid" role="table" [attr.aria-label]="'Qui ouvre ' + f.name">
                <div class="row head" role="row"><span role="columnheader">Rôle</span>@for (r of rights; track r.key) { <span role="columnheader">{{ r.label }}</span> }</div>
                @for (r of roles(); track r.code) {
                  <div class="row" role="row" [class.none]="!has(r.code, 'canRead')">
                    <span role="cell"><strong>{{ r.label }}</strong>
                      @if (r.code === owner) { <small>Ouvre toujours tout</small> }
                      @else if (f.holdsPrices && !r.seesPrices && has(r.code, 'canRead')) { <small class="warn">Ce rôle ne voit pas les prix du client ailleurs : ici, il les lira dans l'Excel.</small> }</span>
                    @for (k of rights; track k.key) {
                      <label role="cell"><input type="checkbox" [checked]="r.code === owner || has(r.code, k.key)" [disabled]="r.code === owner || busy()"
                        [attr.aria-label]="k.label + ', ' + r.label" (change)="tick(r.code, k.key, $any($event.target).checked)" /><span aria-hidden="true">{{ k.short ?? k.label }}</span></label>
                    }
                  </div>
                }
              </div>
              @if (f.byHand) { <p class="hint">{{ f.byHand === 1 ? 'Un chantier a' : f.byHand + ' chantiers ont' }} un accès choisi à la main pour ce dossier : ce choix-là reste.</p> }
              <div class="line">
                <hydra-button kind="main" icon="approve" label="Enregistrer" [busy]="busy()" [disabled]="!drafts()[f.code]" why="Changez un accès pour enregistrer." (press)="save(f)" />
                @if (drafts()[f.code]) { <hydra-button label="Annuler" [disabled]="busy()" (press)="drop(f.code)" /> }
                @else if (f.source === 'COMPANY') { <hydra-button kind="quiet" icon="redo" [label]="back(f)" [disabled]="busy()" (press)="reset(f)" /> }
              </div>
            }
          </section>
        }
      </div>
    } @else { <hydra-loading shape="small" /> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-4); }
    h2, p { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    .split { display: grid; grid-template-columns: 240px minmax(0, 1fr); gap: var(--hy-5); align-items: start; }
    nav { display: grid; gap: var(--hy-1); }
    nav button { display: grid; justify-items: start; align-content: center; min-height: var(--hy-touch); padding: var(--hy-1) var(--hy-3); border: 1px solid transparent; border-radius: var(--hy-r);
      background: none; color: var(--hy-ink); font: 600 var(--hy-text)/1.3 var(--hy-font); text-align: start; cursor: pointer; }
    nav button:hover { background: var(--hy-ground); }
    nav button[aria-current] { background: var(--hy-brand-soft); border-color: var(--hy-brand); }
    nav button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 2px; }
    nav .sub { margin-inline-start: var(--hy-4); font-weight: 400; }
    section { display: grid; gap: var(--hy-3); min-width: 0; }
    .offer { padding: var(--hy-4); border: 1px solid var(--hy-brand); border-radius: var(--hy-r); background: var(--hy-brand-soft); }
    .offer ul { display: grid; gap: var(--hy-1); margin: 0; padding-inline-start: var(--hy-5); }
    .title, .line { display: flex; flex-wrap: wrap; gap: var(--hy-3); align-items: center; }
    .grid { border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    .row { display: grid; grid-template-columns: minmax(0, 1fr) repeat(5, 92px); align-items: center; min-height: var(--hy-touch); padding: 0 var(--hy-3); border-bottom: 1px solid var(--hy-line); }
    .row:last-child { border-bottom: 0; }
    .row.none strong { color: var(--hy-ink-2); font-weight: 400; }
    .head { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 600; }
    .head span:not(:first-child) { text-align: center; }
    label { display: grid; place-items: center; min-height: var(--hy-touch); cursor: pointer; }
    label span { display: none; }
    input { width: 20px; height: 20px; accent-color: var(--hy-brand); }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; }
    .warn { color: var(--hy-wait); }
    .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    @media (max-width: 900px) {
      .split { grid-template-columns: minmax(0, 1fr); }
      nav { display: flex; overflow-x: auto; padding-bottom: var(--hy-1); }
      nav button { flex: none; border-color: var(--hy-line); }
      nav .sub { margin: 0; }
      .head { display: none; }
      .row { grid-template-columns: repeat(5, minmax(0, 1fr)); padding: var(--hy-2) var(--hy-3); }
      .row > span { grid-column: 1 / -1; }
      label { gap: 2px; align-content: center; }
      label span { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    }
  `,
})
export class FolderDefaultsComponent {
  private readonly api = inject(FolderDefaultsService);
  private readonly msgs = inject(MessageService);
  protected readonly rights = RIGHTS;
  protected readonly owner = OWNER;
  protected readonly page = signal<FolderDefaultsPage | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly code = signal('');
  /** What is ticked and not saved yet, by folder: changing folder loses nothing. */
  protected readonly drafts = signal<Record<string, FolderRights[]>>({});

  /** The main folders, the folder of the prices, and the sub-folders of the main folder that is open. */
  protected readonly shown = computed(() => {
    const all = this.page()?.folders ?? [], now = all.find(f => f.code === this.code()), open = now?.parentCode ?? now?.code;
    return all.filter(f => !f.parentCode || f.holdsPrices || f.parentCode === open || !!this.drafts()[f.code]);
  });
  protected readonly chosen = computed(() => this.shown().find(f => f.code === this.code()) ?? this.shown()[0]);
  /** The gérant, the roles that open the folder as it is saved, then the others: a tick does not move its line. */
  protected readonly roles = computed(() => {
    const saved = new Set((this.chosen()?.rights ?? []).map(r => r.roleCode)), rank = (code: string) => code === OWNER ? 0 : saved.has(code) ? 1 : 2;
    return [...(this.page()?.roles ?? [])].sort((a, b) => rank(a.code) - rank(b.code) || a.label.localeCompare(b.label, 'fr'));
  });
  private readonly ticked = computed(() => {
    const f = this.chosen();
    return new Map((f ? this.drafts()[f.code] ?? f.rights : []).map(r => [r.roleCode, r]));
  });

  constructor() { this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.api.page().subscribe({ next: p => { this.page.set(p); this.code.update(c => c || (p.folders.find(f => f.holdsPrices)?.code ?? '')); }, error: () => this.failed.set(true) });
  }

  protected has(role: string, right: Right): boolean { return !!this.ticked().get(role)?.[right]; }
  protected parentName(f: FolderDefault): string { return this.page()?.folders.find(p => p.code === f.parentCode)?.name ?? ''; }
  protected back(f: FolderDefault): string { return f.parentCode && !f.holdsPrices ? `Suivre « ${this.parentName(f)} »` : 'Remettre les valeurs de HYDRA'; }

  /** A right needs « Voir »; without « Voir » there is no right. */
  protected tick(role: string, right: Right, on: boolean): void {
    const f = this.chosen();
    if (!f) return;
    const was = this.ticked().get(role) ?? { roleCode: role, canRead: false, canUpload: false, canDownload: false, canApprove: false, canDelete: false };
    const now = right === 'canRead' && !on ? null : { ...was, canRead: true, [right]: on };
    const next = [...this.ticked().values()].filter(r => r.roleCode !== role);
    this.drafts.update(d => ({ ...d, [f.code]: now ? [...next, now] : next }));
  }

  /** The sub-folder starts with the rights of its main folder. */
  protected apart(f: FolderDefault): void {
    const parent = this.page()?.folders.find(p => p.code === f.parentCode);
    this.drafts.update(d => ({ ...d, [f.code]: [...(parent?.rights ?? []), ...f.also] }));
  }

  protected readonly refused = signal(false);
  protected roleName(code: string): string { return this.page()?.roles.find(r => r.code === code)?.label ?? code; }

  protected answer(yes: boolean): void {
    this.busy.set(true);
    this.api.answer(yes).subscribe({
      next: p => {
        this.busy.set(false); this.page.set(p); this.refused.set(!yes);
        this.msgs.add({ severity: 'success', summary: yes ? 'Accès ouverts' : 'Rien ne change', detail: yes ? "Pour vos chantiers d'aujourd'hui et les prochains." : 'Vous pourrez encore accepter ici.' });
      },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }

  protected drop(code: string): void { this.drafts.update(({ [code]: _, ...rest }) => rest); }

  protected save(f: FolderDefault): void { this.send(f, this.api.change(f.code, this.drafts()[f.code] ?? f.rights)); }
  protected reset(f: FolderDefault): void { this.send(f, this.api.reset(f.code)); }

  private send(f: FolderDefault, call: ReturnType<FolderDefaultsService['reset']>): void {
    this.busy.set(true);
    call.subscribe({
      next: p => {
        this.busy.set(false);
        this.drop(f.code);
        this.page.set(p);
        this.msgs.add({ severity: 'success', summary: 'Enregistré', detail: `Accès au dossier « ${f.name} », pour tous vos chantiers.` });
      },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }
}
