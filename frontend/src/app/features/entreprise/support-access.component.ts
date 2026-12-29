import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { serverMessage } from '@app/core/services/bank.service';
import { ProjectService } from '@app/core/services/project.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { hour, moment, until } from '@app/shared/hour-words';
import { LoadingComponent } from '@app/shared/ui/loading.component';

interface Access {
  id: string; reason: string; role: string; project: string | null; openedBy: string; openedAt: string; endsAt: string; closedAt: string | null; closedBy: string | null;
  enteredAt: string | null; enteredBy: string | null; read: { place: string; times: number; lastAt: string }[];
}
interface Page { open: Access | null; past: Access[]; roles: { id: string; label: string; oneSite: boolean }[] }
const HOURS = [2, 4, 8, 24];

/** T201 « Entreprise > Support »: the gérant opens the door for some hours, sees what was read, and closes. HYDRA closes alone at the hour. */
@Component({
  selector: 'app-support-access',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, FieldComponent, PickComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire l'accès du support." (retry)="load()" /> }
    @else if (page(); as p) {
      @if (p.open; as o) {
        <section>
          <h2>La porte est ouverte jusqu'à {{ end(o.endsAt) }}</h2>
          @if (code(); as c) {
            <p>Donnez ce code à la personne du support, par téléphone. Il ne sera plus affiché.</p>
            <p class="code" aria-label="Code du support">{{ c }}</p>
            <p>Elle l'écrit sur la page <strong>{{ address }}</strong>, avec son nom.</p>
          }
          @if (o.enteredBy) { <hydra-status tone="info" [label]="'Entré à ' + clock(o.enteredAt!) + ' : ' + o.enteredBy" /> }
          @else { <hydra-status tone="wait" label="Personne n'est encore entré" /> }
          <p>Voit ce que voit : <strong>{{ o.role }}</strong>{{ o.project ? ', chantier ' + o.project : '' }}. Lit seulement : ne change rien, n'ouvre aucun fichier.</p>
          @if (error()) { <hydra-error [text]="error()" [canRetry]="false" /> }
          <div class="acts"><hydra-button kind="danger" icon="private" label="Fermer maintenant" [busy]="busy()" (press)="close(o)" /><hydra-button kind="quiet" icon="retry" label="Voir où il en est" (press)="load()" /></div>
        </section>
        <section><h2>Ce qu'il a lu</h2>
          @if (o.read.length) { <ul>@for (r of o.read; track r.place) { <li><span class="name">{{ r.place }}</span><span>à {{ clock(r.lastAt) }}</span></li> }</ul> } @else { <p>Rien encore.</p> }
        </section>
      } @else {
        <section>
          <h2>Pour combien d'heures ouvrez-vous la porte ?</h2>
          <p>Sans vous, le support ne voit rien. Avec un code, il lit pendant ces heures, puis la porte se ferme toute seule.</p>
          <div class="hours" role="group" aria-label="Durée">
            @for (h of hours; track h) { <hydra-button [kind]="h === chosen() ? 'main' : 'plain'" [label]="h + ' heures'" (press)="chosen.set(h)" /> }
          </div>
          <hydra-field label="Il voit ce que voit" for="su-role" help="Jamais plus que ce rôle.">
            <hydra-pick inputId="su-role" [options]="roles()" [chosen]="role()?.label ?? ''" [clearable]="false" (picked)="roleId.set($event?.id ?? '')" />
          </hydra-field>
          @if (role()?.oneSite) {
            <hydra-field label="Sur quel chantier" for="su-site"><hydra-pick inputId="su-site" [options]="sites()" [chosen]="site()?.label ?? ''" [clearable]="false" (picked)="site.set($event)" /></hydra-field>
          }
          <hydra-field label="Pourquoi" for="su-why"><input #w id="su-why" class="hy-input" maxlength="300" placeholder="Une facture ne passe pas" [value]="why()" (input)="why.set(w.value)" /></hydra-field>
          @if (error()) { <hydra-error [text]="error()" [canRetry]="false" /> }
          <div class="acts"><hydra-button kind="main" icon="ok" [label]="'Ouvrir jusqu\\'à ' + ends()" [busy]="busy()" [disabled]="!ready()" why="Écrivez pourquoi et choisissez ce que le support voit." (press)="open()" /></div>
        </section>
      }
      @if (p.past.length) {
        <section><h2>Les fois d'avant</h2>
          <ul>
            @for (x of p.past; track x.id) {
              <li><span class="name">{{ at(x.openedAt) }} : {{ x.reason }}
                  <small>Ouvert par {{ x.openedBy }}, vu comme {{ x.role }}. {{ x.enteredBy ? 'Entré : ' + x.enteredBy + '. A lu : ' + (places(x) || 'rien') + '.' : 'Personne n\\'est entré.' }}</small></span>
                <hydra-status tone="off" [label]="x.closedBy ? 'Fermé par ' + x.closedBy : 'Fermé tout seul à ' + clock(x.closedAt!)" /></li>
            }
          </ul>
        </section>
      }
    } @else { <hydra-loading shape="small" /> }
  `,
  styles: `
    :host { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(320px, 100%), 1fr)); gap: var(--hy-5); align-items: start; }
    section { display: grid; gap: var(--hy-3); min-width: 0; justify-items: start; }
    section > hydra-field, ul { width: 100%; }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    p { margin: 0; color: var(--hy-ink-2); }
    .hours, .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .code { font-size: var(--hy-title-l); font-weight: 700; color: var(--hy-ink); letter-spacing: .06em; }
    ul { margin: 0; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); border-bottom: 1px solid var(--hy-line); }
    .name { flex: 1; min-width: 180px; }
    small { display: block; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
  `,
})
export class SupportAccessComponent {
  private readonly http = inject(HttpClient);
  private readonly asker = inject(AskService);
  protected readonly address = location.host + '/support';
  protected readonly hours = HOURS;
  protected readonly clock = hour;
  protected readonly end = until;
  protected readonly at = moment;
  protected readonly page = signal<Page | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  /** Shown once, here only. */
  protected readonly code = signal('');
  protected readonly chosen = signal(4);
  protected readonly roleId = signal('');
  protected readonly site = signal<PickOption | null>(null);
  protected readonly sites = signal<PickOption[]>([]);
  protected readonly why = signal('');
  protected readonly roles = computed<PickOption[]>(() => (this.page()?.roles ?? []).map(r => ({ id: r.id, label: r.label, detail: r.oneSite ? 'Un chantier' : 'Toute l\'entreprise' })));
  protected readonly role = computed(() => this.page()?.roles.find(r => r.id === this.roleId()));
  protected readonly ends = computed(() => until(new Date(Date.now() + this.chosen() * 3_600_000)));
  protected readonly ready = computed(() => this.why().trim().length > 2 && !!this.role() && (!this.role()!.oneSite || !!this.site()));

  constructor() {
    this.load();
    inject(ProjectService).list().subscribe({ next: l => this.sites.set(l.map(p => ({ id: p.id, label: p.name }))), error: () => this.sites.set([]) });
  }

  protected load(): void {
    this.failed.set(false);
    this.http.get<Page>('/api/company/support').subscribe({
      next: p => {
        this.page.set(p);
        if (!p.open) this.code.set('');
        if (!this.roleId()) this.roleId.set(p.roles.find(r => !r.oneSite && r.label === 'Finance')?.id ?? '');
      },
      error: () => this.failed.set(true),
    });
  }

  protected open(): void {
    if (this.busy() || !this.ready()) return;
    this.busy.set(true);
    this.error.set('');
    this.http.post<{ code: string }>('/api/company/support', { id: crypto.randomUUID(), reason: this.why().trim(), hours: this.chosen(), roleId: this.roleId(), projectId: this.role()?.oneSite ? this.site()?.id : null }).subscribe({
      next: r => { this.busy.set(false); this.why.set(''); this.code.set(r.code); this.load(); },
      error: err => { this.busy.set(false); this.error.set(serverMessage(err, 'La porte ne s\'est pas ouverte. Réessayez.')); this.load(); },
    });
  }

  protected async close(o: Access): Promise<void> {
    if (!await this.asker.ask({ title: 'Fermer l\'accès du support ?', text: `${o.enteredBy ?? 'La personne du support'} ne verra plus rien, tout de suite. Le code ne marchera plus.`, yes: 'Oui, fermer', danger: true })) return;
    this.busy.set(true);
    this.error.set('');
    this.http.post(`/api/company/support/${o.id}/close`, {}).subscribe({
      next: () => { this.busy.set(false); this.load(); },
      error: err => { this.busy.set(false); this.error.set(serverMessage(err, 'L\'accès n\'est pas fermé. Réessayez.')); },
    });
  }

  protected places(a: Access): string { return a.read.map(r => r.place).join(', '); }
}
