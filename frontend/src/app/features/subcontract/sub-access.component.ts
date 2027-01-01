import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { CodeShownComponent } from '@app/shared/code-shown.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent, Tone } from '@app/shared/ui/status.component';
import { SubAccessApi, SubAccessPage, SubCode, SubPerson } from './sub-access.api';

const STATES: Record<SubPerson['state'], [Tone, string]> = {
  ON: ['ok', 'Connecté'], WAITING: ['wait', 'Pas encore connecté'], JOINED: ['bad', 'À rouvrir'], CLOSED: ['off', 'Fermé'],
};
const contracts = (n: number) => n === 0 ? 'aucun contrat' : n === 1 ? '1 contrat' : n + ' contrats';

/** T381 (CS1 to CS5) « Accès au téléphone »: the company opens the door, then gives a code to one person of a subcontractor. Closed in two presses. */
@Component({
  selector: 'app-sub-access',
  imports: [ButtonComponent, CodeShownComponent, DatePipe, ErrorComponent, FieldComponent, LoadingComponent, PanelComponent, PickComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Accès au téléphone des sous-traitants" [(open)]="open">
      <div class="all">
        @if (failed()) { <hydra-error text="Impossible de lire les accès." (retry)="load()" /> }
        @else if (code(); as c) {
          <hydra-code-shown [code]="c" [busy]="busy()" (again)="again()" (closed)="done()" />
        } @else if (page(); as p) {
          <p>Le sous-traitant voit sur son téléphone <strong>ses</strong> contrats, rien d'autre : ni vos prix au client, ni un autre sous-traitant. Il n'a pas de page sur l'ordinateur.</p>
          <div class="door">
            <hydra-status [tone]="p.open ? 'ok' : 'off'" [label]="p.open ? 'Ouvert' : 'Fermé'" />
            @if (p.mayOpen) { <hydra-button [label]="p.open ? 'Fermer à tous' : 'Ouvrir aux sous-traitants'" [kind]="p.open ? 'plain' : 'main'" [busy]="busy()" (press)="door(!p.open)" /> }
            @else if (!p.open) { <span class="hint">Le gérant décide de l'ouvrir.</span> }
          </div>
          @if (p.open) {
            @if (p.firms.length) {
              <section>
                <h3>Donner un accès</h3>
                <hydra-field label="Sous-traitant" for="sa-firm"><hydra-pick inputId="sa-firm" placeholder="Choisir le sous-traitant" [options]="firms()" [chosen]="firm()?.label ?? ''" (picked)="firm.set($event)" /></hydra-field>
                <hydra-field label="Nom de la personne" for="sa-name" help="Celle qui tient le téléphone : le patron ou son chef d'équipe."><input #n id="sa-name" class="hy-input" maxlength="80" [value]="name()" (input)="name.set(n.value)" /></hydra-field>
                <hydra-button kind="main" label="Afficher son code" [disabled]="!firm() || !name().trim()" why="Choisissez le sous-traitant et écrivez le nom." [busy]="busy()" (press)="give()" />
              </section>
            } @else { <p>Aucun sous-traitant pour le moment. Faites d'abord son contrat.</p> }
          }
          @if (p.people.length) {
            <h3>Les accès donnés</h3>
            <ul>
              @for (x of p.people; track x.id) {
                <li>
                  <span class="who"><strong>{{ x.name }}</strong><small>{{ x.firm }}, {{ contracts(x.contracts) }}</small>
                    <small>{{ x.lastSeen ? 'Vu le ' + (x.lastSeen | date: 'dd/MM/yyyy à HH:mm') : 'Accès donné par ' + x.openedBy + ' le ' + (x.openedAt | date: 'dd/MM/yyyy') }}</small>
                    @if (x.state === 'JOINED') { <small class="bad">Sa société a été réunie à une autre : fermez cet accès et donnez-en un nouveau.</small> }</span>
                  <hydra-status [tone]="p.open || x.state === 'CLOSED' ? states[x.state][0] : 'off'" [label]="p.open || x.state === 'CLOSED' ? states[x.state][1] : 'Fermé à tous'" />
                  @if (x.state !== 'CLOSED') {
                    <span class="acts">
                      @if (p.open && x.state !== 'JOINED') { <hydra-button kind="quiet" label="Nouveau code" [busy]="busy()" (press)="again(x)" /> }
                      <hydra-button kind="quiet" label="Fermer l'accès" [busy]="busy()" (press)="close(x)" /></span>
                  }
                </li>
              }
            </ul>
          } @else if (p.open) { <p class="hint">Personne n'a encore d'accès.</p> }
        } @else { <hydra-loading shape="small" /> }
      </div>
    </hydra-panel>
  `,
  styles: `
    .all, section { display: grid; gap: var(--hy-4); }
    section > hydra-button { justify-self: start; }
    p, h3, ul { margin: 0; }
    h3 { font-size: var(--hy-text-m); }
    ul { display: grid; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2) var(--hy-3); padding: var(--hy-3) 0; border-bottom: 1px solid var(--hy-line); }
    .who { display: grid; flex: 1 1 200px; min-width: 0; overflow-wrap: anywhere; }
    small, .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .bad { color: var(--hy-bad); font-weight: 600; }
    .door, .acts { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); }
  `,
})
export class SubAccessComponent {
  private readonly api = inject(SubAccessApi);
  private readonly asker = inject(AskService);
  private readonly msgs = inject(MessageService);
  protected readonly states = STATES;
  protected readonly contracts = contracts;
  protected readonly open = signal(false);
  protected readonly page = signal<SubAccessPage | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly firm = signal<PickOption | null>(null);
  protected readonly name = signal('');
  protected readonly code = signal<SubCode | null>(null);
  protected readonly firms = computed<PickOption[]>(() => (this.page()?.firms ?? []).map(f => ({ id: f.id, label: f.name, detail: contracts(f.contracts) })));

  show(): void { this.code.set(null); this.open.set(true); this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.api.page().subscribe({ next: p => this.page.set(p), error: () => this.failed.set(true) });
  }

  protected async door(open: boolean): Promise<void> {
    if (!open && !await this.asker.ask({ title: 'Fermer l\'accès à tous les sous-traitants ?', yes: 'Oui, fermer', danger: true, text: 'Leurs téléphones ne liront plus rien, tout de suite. Les accès donnés reviennent si vous rouvrez.' })) return;
    this.run(this.api.door(open), open ? 'Ouvert. Donnez maintenant un accès à une personne.' : 'Fermé à tous');
  }

  protected give(): void { this.reveal(this.api.open(this.firm()!.id, this.name().trim())); }

  /** x missing: the code on the screen is over, for the same person. */
  protected again(x?: SubPerson): void {
    const id = x?.id ?? this.code()?.person;
    if (id) this.reveal(this.api.again(id));
  }

  protected async close(x: SubPerson): Promise<void> {
    if (await this.asker.ask({ title: `Fermer l'accès de ${x.name} ?`, yes: 'Oui, fermer', danger: true, text: 'Son téléphone ne lira plus rien, tout de suite. Ce qui a été enregistré reste.' })) this.run(this.api.close(x.id), 'Accès fermé');
  }

  protected done(): void { this.code.set(null); this.firm.set(null); this.name.set(''); this.load(); }

  private reveal(call: Observable<SubCode>): void {
    if (this.busy()) return;
    this.busy.set(true);
    call.subscribe({
      next: c => { this.busy.set(false); this.code.set(c); },
      error: e => this.wrong(e),
    });
  }

  private run(call: Observable<SubAccessPage>, done: string): void {
    if (this.busy()) return;
    this.busy.set(true);
    call.subscribe({ next: p => { this.busy.set(false); this.page.set(p); this.msgs.add({ severity: 'success', summary: done }); }, error: e => this.wrong(e) });
  }

  private wrong(e: unknown): void {
    this.busy.set(false);
    this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 });
  }
}
