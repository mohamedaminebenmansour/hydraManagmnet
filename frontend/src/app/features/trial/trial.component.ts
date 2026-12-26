import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { ProjectService } from '@app/core/services/project.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { Measure, TrialApi, TrialLimits, TrialPage } from './trial.api';
import { MEASURES, TONE, figure, limit } from './trial-words';

function daysAgo(n: number): string {
  const d = new Date(Date.now() - n * 86_400_000);
  return new Intl.DateTimeFormat('fr-CA', { timeZone: 'Africa/Tunis' }).format(d);
}
const FIELDS: [keyof TrialLimits, string][] = [['daysMin', 'Jours avec une saisie, au moins (sur 100)'], ['heardMin', 'Messages écoutés à temps, au moins (sur 100)'],
  ['answeredMin', 'Demandes répondues à temps, au moins (sur 100)'], ['decidedMin', 'Saisies lues à temps, au moins (sur 100)'], ['refusedMax', 'Saisies refusées, au plus (sur 100)']];

/** T189 (docs/modules/trial/spec.md TR1 to TR5) « L'essai »: numbers of one chantier between two dates. Never by person. */
@Component({
  selector: 'app-trial',
  imports: [ButtonComponent, DateInputComponent, EmptyComponent, ErrorComponent, FieldComponent, ListRowComponent, LoadingComponent, MoneyComponent, PageComponent, PanelComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="L'essai" sub="HYDRA sert-il vraiment sur ce chantier ? Des nombres du chantier, jamais d'une personne.">
      <div action class="noprint"><hydra-button icon="document" label="Imprimer" (press)="print()" /></div>
      <div class="ask noprint">
        <hydra-field label="Chantier" for="trial-site"><select id="trial-site" class="hy-input" (change)="site.set($any($event.target).value); load()">@for (s of sites(); track s.id) { <option [value]="s.id" [selected]="s.id === site()">{{ s.name }}</option> }</select></hydra-field>
        <hydra-field label="Du" for="trial-from"><hydra-date-input inputId="trial-from" [value]="from()" (valueChange)="from.set($event); load()" /></hydra-field>
        <hydra-field label="Au" for="trial-to"><hydra-date-input inputId="trial-to" [value]="to()" (valueChange)="to.set($event); load()" /></hydra-field>
      </div>
      @if (none()) { <hydra-empty icon="site" text="Aucun chantier. Créez-en un, puis revenez." /> }
      @else if (failed()) { <hydra-error [text]="failed()" (retry)="load()" /> }
      @else if (page(); as p) {
        <ul class="measures">
          @for (m of p.measures; track m.code) {
            <li>
              <span class="what"><strong>{{ words[m.code].title }}</strong>
                @if (m.state === 'NONE') { <small>{{ words[m.code].none }}</small> }
                @else { <small>{{ limit(m) }}</small>
                  @if (m.more.length) { <small>{{ m.code === 'DAYS' ? 'Sans rien : ' : 'Raisons : ' }}{{ m.more.join(', ') }}</small> }
                  @if (m.state === 'WATCH') { <small class="todo">{{ words[m.code].watch }}</small> } }</span>
              <b>{{ figure(m) }}</b>
              <hydra-status [tone]="tone[m.state][0]" [label]="tone[m.state][1]" />
            </li>
          }
        </ul>
        <section>
          <h2>Par où le chantier parle</h2>
          <dl class="doors"><div><dt>Avec « Dire »</dt><dd>{{ p.doors.said }}</dd></div><div><dt>Par WhatsApp</dt><dd>{{ p.doors.whatsapp }}</dd></div><div><dt>Appels notés</dt><dd>{{ p.doors.calls }}</dd></div></dl>
          <p class="hint">Messages arrivés entre ces deux dates, pour tout le chantier. Ni bien ni mal : ces nombres disent seulement quelle porte sert.</p>
        </section>
        <section>
          <h2>Écrit deux fois : HYDRA et l'Excel</h2>
          @for (t of p.twice; track t.month) {
            <p><strong>{{ month(t.month) }}</strong> : {{ t.payments }} {{ t.payments > 1 ? 'paiements écrits' : 'paiement écrit' }} dans les deux.
              @if (t.same) { <hydra-status tone="ok" label="Même total" /> Pour ce chantier et ce mois, l'Excel n'apprend rien de plus. }
              @else { <hydra-status tone="wait" label="Écart" /> HYDRA <hydra-money [value]="t.hydra" />, Excel <hydra-money [value]="t.excel" />. }</p>
          } @empty { <p>Aucun mois comparé : dans « Clôtures », ouvrez le mois, puis « Comparer avec mon Excel ».</p> }
        </section>
        <section class="noprint">
          <hydra-list-row icon="info" title="Les soucis" detail="Ce que vos équipes disent de HYDRA" [count]="open(p)" link="/soucis" />
          <hydra-list-row icon="document" title="Une fiche par rôle" detail="Une page à imprimer pour une personne qui commence" link="/fiches-de-role" />
          <hydra-list-row icon="settings" title="Changer les limites" detail="Les limites proposées viennent du plan, pas d'une étude" (press)="change(p.limits)" />
        </section>
        <p class="hint">HYDRA ne voit pas : la batterie du téléphone, une saisie restée dans un téléphone perdu, une personne qu'on a aidée. Demandez-le sur place. Le dimanche n'est pas compté ; les jours fériés ne sont pas connus.</p>
      } @else { <hydra-loading /> }
    </hydra-page>
    <hydra-panel title="Les limites de l'essai" kind="sheet" [(open)]="changing">
      <div class="form">@for (f of fields; track f[0]) { <hydra-field [label]="f[1]" [for]="'limit-' + f[0]"><input class="hy-input" type="number" min="0" max="100" [id]="'limit-' + f[0]" [value]="typed()[f[0]]" (input)="set(f[0], +$any($event.target).value)" /></hydra-field> }</div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .ask { display: grid; grid-template-columns: 2fr 1fr 1fr; gap: var(--hy-3); margin-bottom: var(--hy-4); }
    .measures { display: grid; gap: var(--hy-2); margin: 0 0 var(--hy-4); padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: minmax(0, 1fr) auto 150px; align-items: center; gap: var(--hy-3); padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .what { display: grid; gap: var(--hy-1); }
    b { font-size: var(--hy-text-l); font-variant-numeric: tabular-nums; white-space: nowrap; }
    small, .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); } .todo { color: var(--hy-wait); font-weight: 600; }
    section { margin-bottom: var(--hy-4); } h2 { margin: 0 0 var(--hy-2); font-size: var(--hy-text-l); }
    section p { margin: 0 0 var(--hy-2); }
    .doors { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: var(--hy-2); margin: 0 0 var(--hy-2); }
    .doors div { display: grid; gap: var(--hy-1); padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    dt { color: var(--hy-ink-2); font-size: var(--hy-text-s); } dd { margin: 0; font-size: var(--hy-text-l); font-weight: 700; font-variant-numeric: tabular-nums; }
    .form { display: grid; gap: var(--hy-3); }
    @media (max-width: 640px) { .ask { grid-template-columns: 1fr 1fr; } .ask hydra-field:first-child { grid-column: 1 / -1; } li { grid-template-columns: minmax(0, 1fr) auto; } li hydra-status { grid-column: 1 / -1; } }
    @media print { .noprint { display: none; } li { break-inside: avoid; } }
  `,
})
export class TrialComponent {
  private readonly api = inject(TrialApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  protected readonly words = MEASURES;
  protected readonly tone = TONE;
  protected readonly figure = figure;
  protected readonly limit = limit;
  protected readonly fields = FIELDS;
  protected readonly sites = signal<{ id: string; name: string }[]>([]);
  protected readonly none = signal(false);
  protected readonly site = signal('');
  protected readonly from = signal(this.route.snapshot.queryParamMap.get('du') ?? daysAgo(13));
  protected readonly to = signal(this.route.snapshot.queryParamMap.get('au') ?? daysAgo(0));
  protected readonly page = signal<TrialPage | null>(null);
  protected readonly failed = signal('');
  protected readonly changing = signal(false);
  protected readonly busy = signal(false);
  protected readonly typed = signal<TrialLimits>({ daysMin: 80, heardMin: 90, answeredMin: 90, decidedMin: 90, refusedMax: 10 });
  private asked = 0;

  constructor() {
    inject(ProjectService).options().pipe(takeUntilDestroyed()).subscribe({
      next: list => {
        const wanted = this.route.snapshot.queryParamMap.get('chantier');
        this.sites.set(list);
        this.none.set(!list.length);
        this.site.set(list.find(p => p.id === wanted)?.id ?? list[0]?.id ?? '');
        this.load();
      },
      error: () => this.failed.set('Impossible de lire les chantiers.'),
    });
  }

  protected load(): void {
    if (!this.site() || !this.from() || !this.to()) return;
    const n = ++this.asked;
    this.failed.set('');
    void this.router.navigate([], { relativeTo: this.route, queryParams: { chantier: this.site(), du: this.from(), au: this.to() }, replaceUrl: true });
    this.api.page(this.site(), this.from(), this.to()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { if (n === this.asked) this.page.set(p); }, error: e => { if (n === this.asked) this.failed.set(serverMessage(e, "Impossible de lire l'essai.")); },
    });
  }

  protected open(p: TrialPage): number { return p.measures.find((m: Measure) => m.code === 'TROUBLE')?.done ?? 0; }
  protected month(m: string): string { return new Intl.DateTimeFormat('fr-FR', { month: 'long', year: 'numeric' }).format(new Date(m + '-15')); }
  protected print(): void { window.print(); }
  protected change(l: TrialLimits): void { this.typed.set({ ...l }); this.changing.set(true); }
  protected set(k: keyof TrialLimits, v: number): void { this.typed.update(t => ({ ...t, [k]: v })); }

  protected save(): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.api.limits(this.typed()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.changing.set(false); this.msgs.add({ severity: 'success', summary: 'Limites enregistrées' }); this.load(); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Essayez encore.') }); },
    });
  }
}
