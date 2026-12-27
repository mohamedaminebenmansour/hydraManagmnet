import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, linkedSignal, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { Marker, SiteMapComponent, Track } from './site-map.component';
import { PlaceApi, PlacePage, Spot, WorkLine } from './place.api';
import { count, freshness, readSpot, ticketTone } from './place-words';

/** T250, T251 (docs/modules/place/README.md): what was seen, where, and a message left on the place it is about. */
@Component({
  selector: 'app-place-map',
  imports: [ButtonComponent, DatePipe, EmptyComponent, FieldComponent, PanelComponent, SiteMapComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (start() || markers().length || tracks().length) {
      @if (page().mayMessage) {
        <div class="bar">@if (aiming()) { <strong role="status">Touchez l'endroit sur la carte.</strong><hydra-button kind="quiet" icon="close" label="Annuler" (press)="aiming.set(false)" /> }
          @else { <hydra-button kind="main" icon="problem" label="Laisser un message ici" (press)="aiming.set(true)" /> }</div>
      }
      <app-site-map [markers]="markers()" [tracks]="tracks()" [start]="start()" [background]="page().setting.background" [chosen]="chosen()" [aiming]="aiming()" [aimed]="spot()" (pick)="pick($event)" (touched)="aim($event)" />
      <p class="key"><span><i class="new"></i> photo récente (2 jours)</span><span><i class="week"></i> de la semaine</span><span><i class="old"></i> plus ancienne</span><span><i class="bad"></i> problème</span><span><i class="info"></i> message</span></p>
      @if (photo(); as p) { <section class="card shown" aria-label="Photo choisie"><a [href]="p.url" target="_blank" rel="noopener"><img [src]="p.url" [alt]="p.title || 'Photo du chantier'" /></a>
        <div><b>{{ p.title || 'Photo du chantier' }}</b><small>{{ p.at | date: 'dd/MM/yyyy, HH:mm' }}, {{ p.who }}{{ p.accuracy ? ' · position à ' + near(p.accuracy) + ' m près' : '' }}</small><hydra-button icon="document" label="Ouvrir la saisie" [link]="'/terrain/' + p.entryId" /></div></section> }
    } @else { <hydra-empty icon="map" [text]="page().mayPlan ? 'Dites où est le chantier : la carte s\\'ouvre au bon endroit.' : 'Pas encore de position. Les photos prises avec l\\'application du téléphone apparaissent ici.'" /> }
    @if (!page().position && page().proposed && page().mayPlan) { <p class="tip">La carte s'ouvre sur la dernière photo. <hydra-button icon="ok" label="C'est bien le chantier" [busy]="busy()" (press)="place(page().proposed!)" /></p> }
    @if (page().unplaced) { <p class="muted">{{ hidden() }} : le téléphone n'a pas donné de position. Elles restent dans les saisies.</p> }
    @if (page().spots?.length) {
      <section class="card" aria-label="Messages sur la carte"><h2>Messages sur la carte</h2><ul>@for (m of page().spots!; track m.ticketId) {
        <li><button type="button" (click)="chosen.set(m.ticketId)"><b><bdi>{{ m.title }}</bdi></b><small>{{ m.at | date: 'dd/MM' }}{{ m.forWhom ? ', pour ' + m.forWhom : ', pour personne encore' }}</small></button>
          <hydra-status [tone]="tone(m)" [label]="m.open ? 'Ouvert' : 'Réglé'" /><hydra-button label="Ouvrir" icon="open" [link]="'/tickets/' + m.ticketId" /></li> }</ul></section>
    }
    <div class="bar">
      @if (page().mayPlan) { <hydra-button icon="here" [label]="page().position ? 'Changer la position du chantier' : 'Dire où est le chantier'" (press)="typing.set(true)" /> }
      @if (page().setting.canSwitch) { <hydra-button kind="quiet" icon="map" [label]="page().setting.background ? 'Enlever les rues' : 'Montrer les rues'" (press)="streets()" /> }
    </div>

    <hydra-panel title="Où est le chantier ?" [(open)]="typing" kind="window">
      <hydra-field label="Latitude et longitude" for="pm-spot" help="Sur la carte de votre téléphone, appuyez longtemps sur l'endroit puis copiez les deux nombres." [error]="wrong()"><input #i id="pm-spot" class="hy-input" autocomplete="off" placeholder="36.8065, 10.1815" (keydown.enter)="type(i.value)" /></hydra-field>
      <hydra-button foot label="Annuler" (press)="typing.set(false)" /><hydra-button foot kind="main" icon="ok" label="Enregistrer" [busy]="busy()" (press)="type(i.value)" />
    </hydra-panel>
    <hydra-panel title="Message sur la carte" [(open)]="writing" [dirty]="!!words()">
      <div class="form">
        <div role="radiogroup" aria-label="Quoi" class="two"><button type="button" role="radio" [attr.aria-checked]="problem()" [class.on]="problem()" (click)="problem.set(true)">Un problème</button><button type="button" role="radio" [attr.aria-checked]="!problem()" [class.on]="!problem()" (click)="problem.set(false)">À faire ou à répondre</button></div>
        <hydra-field label="Message" for="pm-text"><textarea #t id="pm-text" class="hy-input" rows="4" maxlength="1000" placeholder="Ex. : reprendre la clôture ici avant demain" [value]="words()" (input)="words.set(t.value)"></textarea></hydra-field>
        <hydra-field label="Pour qui" for="pm-who" help="Seulement les personnes qui voient ce chantier."><select #w id="pm-who" class="hy-input" (change)="who.set(w.value)"><option value="">Le bureau choisira</option>@for (r of page().readers ?? []; track r.id) { <option [value]="r.id" [selected]="r.id === who()">{{ r.name }}</option> }</select></hydra-field>
        <label class="check"><input #u type="checkbox" [checked]="urgent()" (change)="urgent.set(u.checked)" /> C'est urgent</label>
      </div>
      <hydra-button foot kind="main" icon="send" label="Envoyer" [busy]="busy()" [disabled]="words().trim().length < 3" (press)="send()" />
    </hydra-panel>
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); grid-template-columns: minmax(0, 1fr); }
    .bar, .key, .tip { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2) var(--hy-3); }
    p { margin: 0; } .key, .muted, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .key span { display: inline-flex; align-items: center; gap: var(--hy-1); } .key i { width: 14px; height: 14px; border: 2px solid var(--hy-brand); border-radius: 50%; }
    .new { background: var(--hy-brand); } .key .old { border-color: var(--hy-field-line); } .key .bad { border-color: var(--hy-bad); border-radius: 3px; background: var(--hy-bad); } .key .info { border-color: var(--hy-info); border-radius: 3px; background: var(--hy-info); }
    .tip { padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-info-soft); }
    .card { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    .shown { display: flex; flex-wrap: wrap; gap: var(--hy-4); padding: var(--hy-3); } .shown img { display: block; max-width: 260px; max-height: 200px; border-radius: var(--hy-r); } .shown div { display: grid; align-content: start; justify-items: start; gap: var(--hy-2); }
    h2 { margin: 0; padding: var(--hy-3) var(--hy-4); font-size: var(--hy-text-l); }
    ul { margin: 0; padding: 0; list-style: none; } li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); padding: var(--hy-1) var(--hy-4); border-top: 1px solid var(--hy-line); }
    li button { flex: 1 1 200px; min-height: var(--hy-touch); padding: var(--hy-1) 0; border: 0; background: none; color: var(--hy-ink); font: 400 var(--hy-text)/1.3 var(--hy-font); text-align: left; cursor: pointer; } small { display: block; }
    .form { display: grid; gap: var(--hy-4); } .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-2); }
    .two button { min-height: 56px; border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: 600 var(--hy-text)/1.2 var(--hy-font); cursor: pointer; } .two .on { border-color: var(--hy-brand); background: var(--hy-brand); color: var(--hy-on-brand); }
    button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .check { display: flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); font-weight: 600; } .check input { width: 22px; height: 22px; }
  `,
})
export class PlaceMapComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  private readonly gone = inject(DestroyRef);
  readonly page = input.required<PlacePage>();
  readonly changed = output<void>();
  protected readonly chosen = linkedSignal({ source: () => this.page().projectId, computation: () => '' });
  protected readonly aiming = signal(false);
  protected readonly spot = signal<Spot | null>(null);
  protected readonly typing = signal(false);
  protected readonly wrong = signal('');
  protected readonly writing = signal(false);
  protected readonly words = signal('');
  protected readonly who = signal('');
  protected readonly problem = signal(true);
  protected readonly urgent = signal(false);
  protected readonly busy = signal(false);
  protected readonly tone = ticketTone;
  protected readonly near = Math.round;
  private message = '';
  protected readonly start = computed(() => this.page().position ?? this.page().proposed);
  protected readonly photo = computed(() => this.page().photos.find(p => p.entryId === this.chosen()));
  protected readonly hidden = computed(() => `${count(this.page().unplaced, 'photo n\'est pas', 'photos ne sont pas')} sur la carte`);
  protected readonly tracks = computed(() => this.page().lines.flatMap(tracksOf));
  protected readonly markers = computed<Marker[]>(() => [
    ...[...this.page().photos].reverse().map(p => ({ id: p.entryId, lat: p.lat, lng: p.lng, icon: 'photo' as const, look: freshness(p.at), say: `Photo de ${p.who}${p.title ? ' : ' + p.title : ''}` })),
    ...(this.page().spots ?? []).map(m => ({ id: m.ticketId, lat: m.lat, lng: m.lng, icon: 'problem' as const, look: ticketTone(m) as 'bad' | 'info' | 'ok', say: `Message : ${m.title}` })),
    ...(this.page().position ? [{ id: 'site', ...this.page().position!, icon: 'site' as const, look: 'site' as const, say: 'Le chantier' }] : []),
  ]);

  protected pick(id: string): void { this.chosen.set(this.chosen() === id ? '' : id); }
  protected aim(p: Spot): void { this.spot.set({ lat: round(p.lat), lng: round(p.lng) }); this.aiming.set(false); this.message = crypto.randomUUID(); this.words.set(''); this.who.set(''); this.urgent.set(false); this.writing.set(true); }
  protected type(text: string): void { const s = readSpot(text); this.wrong.set(s ? '' : 'Deux nombres : la latitude puis la longitude, comme 36.8065, 10.1815.'); if (s) this.place(s); }
  protected place(s: Spot): void { this.run(this.api.place(this.page().projectId!, { lat: round(s.lat), lng: round(s.lng) }), 'Position enregistrée', () => this.typing.set(false)); }
  protected send(): void {
    this.run(this.api.message({ ...this.spot()!, id: this.message, projectId: this.page().projectId!, text: this.words(), assignedToId: this.who() || null, problem: this.problem(), urgent: this.urgent() }), 'Message laissé sur la carte', () => { this.writing.set(false); this.spot.set(null); });
  }
  protected async streets(): Promise<void> {
    const on = !this.page().setting.background;
    if (on && !await this.asker.ask({ title: 'Montrer les rues ?', text: 'Les rues viennent d\'OpenStreetMap, un service gratuit hors de HYDRA. Il verra quelle zone de la carte est regardée, jamais vos photos ni vos noms. Ce choix vaut pour toute l\'entreprise.', yes: 'Oui, montrer les rues' })) return;
    this.run(this.api.settings({ background: on }), on ? 'Les rues sont affichées' : 'Les rues ne sont plus affichées', () => undefined);
  }
  private run(act: import('rxjs').Observable<unknown>, said: string, after: () => void): void {
    if (this.busy()) return;
    this.busy.set(true);
    act.pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); after(); this.msgs.add({ severity: 'success', summary: said }); this.changed.emit(); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est enregistré. Réessayez.') }); },
    });
  }
}

const round = (d: number) => Math.round(d * 1e6) / 1e6;

/** The line, and on it what was seen for the step that went furthest. A line without positions is not drawn. */
function tracksOf(l: WorkLine): Track[] {
  const pts = l.points.filter(p => p.lat !== null).map(p => ({ pk: p.pk, lat: p.lat!, lng: p.lng! }));
  if (pts.length < 2) return [];
  const at = (pk: number) => { const i = Math.max(1, pts.findIndex(p => p.pk >= pk)), a = pts[i - 1], b = pts[i], t = Math.max(0, Math.min(1, (pk - a.pk) / (b.pk - a.pk || 1))); return { lat: a.lat + t * (b.lat - a.lat), lng: a.lng + t * (b.lng - a.lng) }; };
  const cut = (from: number, to: number) => [at(from), ...pts.filter(p => p.pk > from && p.pk < to), at(to)];
  const best = [...l.steps].sort((a, b) => b.seen + b.accepted - a.seen - a.accepted)[0];
  return [{ id: l.id, points: pts, look: 'plan' }, ...(best?.parts ?? []).filter(p => p.state !== 'PENDING').map(p => ({ id: `${l.id}:${p.id}`, points: cut(p.from, p.to), look: p.state === 'SEEN' ? 'seen' as const : 'done' as const })).sort((a, b) => b.look.localeCompare(a.look))];
}
