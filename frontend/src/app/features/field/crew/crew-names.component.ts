import { ChangeDetectionStrategy, Component, DestroyRef, inject, model, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { CrewImportComponent } from './crew-import.component';
import { CrewApi, CrewPeople, CrewPerson } from './crew.api';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** T215 « Nos gens » (PT-5 to PT-9, D313): the names of our own employees. Off until the gérant switches it on; a name and a trade, nothing else. */
@Component({
  selector: 'app-crew-names',
  imports: [LoadingComponent, ButtonComponent, CrewImportComponent, DatePipe, ErrorComponent, FieldComponent, IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Nos gens" [(open)]="open" [dirty]="!!edited()">
      <div class="stack">
        @if (failed()) { <hydra-error text="Impossible de lire la liste." (retry)="load()" /> }
        @else if (list(); as p) {
          @if (!p.on) {
            <p>Aujourd'hui, HYDRA compte les personnes par métier : « 4 poseurs ». Avec les noms, le chef d'équipe touche seulement qui est absent, et vous voyez les jours de chacun.</p>
            <ul class="rules"><li>Un nom ou un surnom, et un métier. Jamais de numéro, de photo, de position ni de salaire.</li>
              <li>Vos employés seulement, pas les ouvriers d'un sous-traitant.</li><li>Un nom s'efface pour toujours quand vous le demandez.</li></ul>
            @if (p.canSwitch) {
              <label class="told"><input type="checkbox" [checked]="told()" (change)="told.set($any($event.target).checked)" /> Mes employés sont prévenus, et la déclaration de données personnelles est faite.</label>
              <div><hydra-button kind="main" icon="ok" label="Utiliser les noms" [disabled]="!told()" why="Cochez d'abord la phrase ci-dessus." [busy]="busy()" (press)="turn(true)" /></div>
            } @else { <p class="hint">Le gérant peut l'activer ici.</p> }
          } @else {
            <div class="find">
              <hydra-field label="Chercher" for="cn-q"><input #q id="cn-q" class="hy-input" type="search" placeholder="Nom ou métier" [value]="asked()" (change)="asked.set(q.value.trim()); go(0)" /></hydra-field>
              <hydra-field label="Voir" for="cn-old"><select #o id="cn-old" class="hy-input" (change)="old.set(o.value === '1'); go(0)"><option value="">Présents dans l'entreprise</option><option value="1" [selected]="old()">Partis</option></select></hydra-field>
            </div>
            <p class="hint" aria-live="polite">{{ p.total }} personne{{ p.total > 1 ? 's' : '' }}. Un nom écrit dans une fiche du jour arrive ici tout seul.</p>
            <ul class="people">
              @for (x of p.items; track x.id) {
                <li>
                  <span><strong>{{ x.name }}</strong><small>{{ x.trade }}@if (x.lastDay) { · vu le {{ x.lastDay | date: 'dd/MM/yyyy' }}, {{ x.lastSite }} }</small></span>
                  @if (p.canWrite) { <hydra-button kind="quiet" icon="work" label="Modifier" (press)="edit(x)" /> }
                </li>
              } @empty { <li>Personne ici.</li> }
            </ul>
            @if (p.total > p.size) {
              <div class="pages"><hydra-button icon="back" label="Avant" [disabled]="!p.page" (press)="go(p.page - 1)" /><span>Page {{ p.page + 1 }} sur {{ pages(p) }}</span>
                <hydra-button icon="open" label="Après" [disabled]="p.page + 1 >= pages(p)" (press)="go(p.page + 1)" /></div>
            }
            @if (edited(); as e) {
              <form class="edit" (submit)="$event.preventDefault(); save()">
                <h3>{{ e.id ? 'Modifier' : 'Ajouter une personne' }}</h3>
                <hydra-field label="Nom utilisé sur le chantier" for="cn-name"><input #n id="cn-name" class="hy-input" maxlength="60" [value]="e.name" (input)="patch({ name: n.value })" /></hydra-field>
                <hydra-field label="Métier" for="cn-trade"><input #t id="cn-trade" class="hy-input" maxlength="60" [value]="e.trade" (input)="patch({ trade: t.value })" /></hydra-field>
                <div class="acts">
                  <hydra-button kind="main" icon="ok" label="Enregistrer" type="submit" [busy]="busy()" />
                  <hydra-button label="Annuler" (press)="edited.set(null)" />
                  @if (e.id) {
                    <hydra-button kind="quiet" icon="remove" [label]="e.archived ? 'Remettre dans la liste' : 'Est parti'" (press)="save(!e.archived)" />
                    @if (p.canSwitch) { <hydra-button kind="danger" icon="remove" label="Effacer le nom" (press)="erase(e)" /> }
                  }
                </div>
              </form>
            } @else if (p.canWrite) { <div class="acts"><hydra-button icon="add" label="Ajouter une personne" (press)="edit(null)" /></div><app-crew-import (done)="load(); changed.emit()" /> }
            @if (p.canSwitch && !edited()) { <div class="off"><hydra-button kind="quiet" label="Ne plus utiliser les noms" (press)="stop()" /></div> }
          }
          @if (error()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ error() }}</p> }
        } @else { <hydra-loading shape="small" /> }
      </div>
    </hydra-panel>
  `,
  styles: `
    .stack { display: grid; gap: var(--hy-3); }
    p, h3 { margin: 0; }
    h3 { font-size: var(--hy-text); }
    .hint, small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .rules { display: grid; gap: var(--hy-1); margin: 0; padding-inline-start: var(--hy-5); }
    .told { display: flex; gap: var(--hy-2); align-items: center; min-height: var(--hy-touch); font-weight: 600; cursor: pointer; }
    .told input { flex: none; width: 22px; height: 22px; accent-color: var(--hy-brand); }
    .find { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); }
    .people { margin: 0; padding: 0; list-style: none; border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    .people li { display: flex; align-items: center; justify-content: space-between; gap: var(--hy-3); min-height: var(--hy-touch); padding: var(--hy-2) var(--hy-3); }
    .people li + li { border-top: 1px solid var(--hy-line); }
    .people span { display: grid; min-width: 0; overflow-wrap: anywhere; }
    .pages, .acts { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); }
    .edit { display: grid; gap: var(--hy-3); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-ground); }
    .off { padding-top: var(--hy-3); border-top: 1px solid var(--hy-line); }
    .bad { display: flex; gap: var(--hy-1); color: var(--hy-bad); font-weight: 600; }
    @media (max-width: 480px) { .find { grid-template-columns: 1fr; } }
  `,
})
export class CrewNamesComponent {
  readonly open = model(false);
  /** The switch or a name changed: the page behind reads again. */
  readonly changed = output<void>();
  private readonly api = inject(CrewApi);
  private readonly asker = inject(AskService);
  private readonly gone = inject(DestroyRef);
  protected readonly list = signal<CrewPeople | null>(null);
  protected readonly failed = signal(false);
  protected readonly error = signal('');
  protected readonly busy = signal(false);
  protected readonly told = signal(false);
  protected readonly asked = signal('');
  protected readonly old = signal(false);
  protected readonly edited = signal<{ id: string | null; name: string; trade: string; archived: boolean; version: number | null } | null>(null);
  private page = 0;

  constructor() { this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.api.people({ q: this.asked(), archived: String(this.old()), page: String(this.page) }).pipe(takeUntilDestroyed(this.gone))
      .subscribe({ next: p => this.list.set(p), error: () => this.failed.set(true) });
  }
  protected go(page: number): void { this.page = page; this.load(); }
  protected pages(p: CrewPeople): number { return Math.ceil(p.total / p.size); }
  protected edit(x: CrewPerson | null): void {
    this.error.set('');
    this.edited.set(x ? { id: x.id, name: x.name, trade: x.trade, archived: x.archived, version: x.version } : { id: null, name: '', trade: '', archived: false, version: null });
  }
  protected patch(change: { name?: string; trade?: string }): void { this.edited.update(e => e && { ...e, ...change }); }

  protected save(archived?: boolean): void {
    const e = this.edited();
    if (!e || this.busy()) return;
    this.send(this.api.savePerson(e.id, { name: e.name.trim(), trade: e.trade.trim(), archived: archived ?? e.archived, version: e.version }));
  }
  protected turn(on: boolean): void { this.send(this.api.switchNames(on, this.told())); }
  protected async stop(): Promise<void> {
    if (await this.asker.ask({ title: 'Ne plus utiliser les noms ?', text: 'Les noms sont cachés partout, les jours comptés restent. Ils ne sont pas effacés : pour cela, effacez chaque nom.', yes: 'Oui, cacher les noms' })) this.turn(false);
  }
  protected async erase(e: { id: string | null; name: string }): Promise<void> {
    if (await this.asker.ask({ title: `Effacer « ${e.name} » pour toujours ?`, text: 'Ses jours restent comptés, sous « Nom effacé ». Personne ne pourra retrouver ce nom dans HYDRA.', yes: 'Oui, effacer le nom', danger: true })) this.send(this.api.erase(e.id!));
  }

  private send(call: Observable<void>): void {
    this.busy.set(true);
    this.error.set('');
    call.pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.edited.set(null); this.load(); this.changed.emit(); },
      error: err => { this.busy.set(false); this.error.set(serverMessage(err, 'Rien n\'est enregistré. Réessayez.')); },
    });
  }
}
