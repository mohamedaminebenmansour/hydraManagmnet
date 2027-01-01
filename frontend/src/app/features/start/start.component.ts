import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Observable, switchMap, tap } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { serverMessage } from '@app/core/services/bank.service';
import { dateText } from '@app/shared/forms/date-text';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { SizeCode } from '@app/features/entreprise/size-circuit.api';
import { SizeStartComponent } from './size-start.component';
import { CompanyStartLine, StartApi, StartLineCode, StartNeed, StartPage } from './start.api';
import { LINES, firstToDo, needView } from './start-words';

/** T157 (docs/modules/platform/mise-en-route.md) « Mise en route »: six lines, what is missing in each one, one click from the page where it is done. */
@Component({
  selector: 'app-start',
  imports: [RouterLink, ButtonComponent, ErrorComponent, IconComponent, ListRowComponent, LoadingComponent, PageComponent, SizeStartComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Mise en route" sub="Six lignes, dans l'ordre. Vous pouvez arrêter et reprendre : rien n'est perdu.">
      @if (failed()) { <hydra-error text="Impossible de lire la mise en route." (retry)="load()" /> }
      @else if (page(); as p) {
        <div class="top">
          <div class="bar" role="progressbar" aria-label="Lignes terminées" [attr.aria-valuenow]="p.done" aria-valuemin="0" [attr.aria-valuemax]="p.lines.length"><i [style.width.%]="p.done * 100 / p.lines.length"></i></div>
          <p><strong>{{ p.done }} sur {{ p.lines.length }}</strong> {{ p.done === p.lines.length ? ': vous pouvez travailler avec HYDRA.' : p.done > 1 ? 'terminées.' : 'terminée.' }}</p>
        </div>
        <ol>
          @for (l of p.lines; track l.code) {
            <li [class.done]="l.state !== 'TODO'">
              <button type="button" class="head" [attr.aria-expanded]="open() === l.code" (click)="open.set(open() === l.code ? null : l.code)">
                <span class="no">@if (l.state === 'TODO') { {{ $index + 1 }} } @else { <hydra-icon name="ok" /> }</span>
                <span class="words"><strong>{{ words[l.code].title }}</strong><small>{{ said(l) }}</small></span>
                <hydra-status [tone]="l.state === 'TODO' ? 'wait' : l.state === 'DONE' ? 'ok' : 'off'" [label]="l.state === 'TODO' ? 'À faire' : l.state === 'DONE' ? 'Fait' : words[l.code].none" />
                <hydra-icon name="more" />
              </button>
              @if (open() === l.code) {
                @for (n of l.needs; track $index) {
                  @if (n.code !== 'SIZE') {
                    @let v = view(n);
                    <hydra-list-row [icon]="v.icon" [title]="v.title" [detail]="v.detail" [link]="v.link" [params]="v.params" (press)="n.code === 'BANK_OPENING' && opening(n)" />
                  }
                }
                @if (l.code === 'COMPANY') {
                  <div class="acts">@if (p.rates; as r) { <p>Taux relus par {{ r.by }}, le {{ day(r.on) }} : {{ r.reason }}</p> <hydra-button kind="quiet" icon="redo" label="À relire" [busy]="busy()" (press)="back('RATES')" /> }
                    @else { <hydra-button icon="ok" label="Taux relus avec le comptable" [busy]="busy()" (press)="rates()" /> }</div>
                }
                @if (l.code === 'CONTRACTS' && l.state === 'TODO') { <div class="acts"><hydra-button icon="team" label="Sous-traitants" link="/sous-traitants" /> <hydra-button icon="history" label="Soldes de départ" link="/soldes-de-depart" /></div> }
                @if (l.maySkip && l.state === 'TODO') { <div class="acts"><hydra-button kind="quiet" [label]="words[l.code].none" [busy]="busy()" (press)="skip(l)" /></div> }
                @if (l.mark; as m) { <div class="acts"><p>{{ m.reason }} <em>{{ m.by }}, le {{ day(m.on) }}</em></p><hydra-button kind="quiet" icon="redo" label="Remettre" [busy]="busy()" (press)="back(l.code)" /></div> }
                @if (l.code === 'PEOPLE') { <app-size-start [page]="p" [busy]="busy()" (choose)="choose($event)" /> }
              }
            </li>
          }
        </ol>
        @if (p.morning === 'ASK') {
          <section class="morning">
            <h2><hydra-icon name="bell" /> Envoyer l'e-mail du matin ?</h2>
            <p>À 07:00, chaque personne reçoit ce qui attend son action. Rien n'attend : pas d'e-mail. Aucun montant ni aucun nom n'est écrit dedans, et chacun peut l'arrêter pour soi.</p>
            <div class="answers">
              <hydra-button icon="ok" label="Oui, chaque matin" [busy]="busy()" (press)="send(api.morning(), 'E-mail du matin mis en place')" />
              <hydra-button kind="quiet" label="Pas maintenant" [busy]="busy()" (press)="send(api.mark('MORNING', 'Pas maintenant'), 'Noté : il reste dans Réglages')" />
            </div>
          </section>
        } @else if (p.morning) {
          <p class="answered"><hydra-icon [name]="p.morning === 'ON' ? 'ok' : 'none'" /> E-mail du matin : {{ p.morning === 'ON' ? 'envoyé' : 'pas envoyé' }}. <a routerLink="/entreprise" [queryParams]="{ onglet: 'emails' }">Changer</a></p>
        }
        <section>
          <h2>Menu {{ p.simpleMenu ? 'simple' : 'complet' }}</h2>
          <p>{{ p.simpleMenu ? 'Chaque menu montre les pages du début ; les autres sont sous « Plus ».' : 'Toutes les pages sont montrées, rangées par groupe.' }} Pour toute la société. Les droits ne changent pas.</p>
          <hydra-button [icon]="p.simpleMenu ? 'more' : 'narrow'" [label]="p.simpleMenu ? 'Montrer toutes les pages' : 'Revenir au menu simple'" [busy]="busy()" (press)="menu(p)" />
        </section>
        <section>
          <h2>Ce que vous n'utilisez pas</h2>
          <p>Mettez-le de côté : moins de pages pour tout le monde, et rien n'est effacé.</p>
          <hydra-button icon="pieces" label="Ce que nous utilisons" link="/entreprise/modules" />
        </section>
        @if (p.done < p.lines.length) {
          <hydra-button kind="quiet" [icon]="p.onHome ? 'close' : 'home'" [label]="p.onHome ? 'Ne plus la montrer sur l\\'accueil' : 'La montrer sur l\\'accueil'" [busy]="busy()" (press)="home(p)" />
        }
      } @else { <hydra-loading /> }
    </hydra-page>
  `,
  styles: `
    .top { margin-bottom: var(--hy-4); }
    p { margin: var(--hy-2) 0 0; color: var(--hy-ink-2); }
    .bar { height: 8px; border-radius: var(--hy-r-s); background: var(--hy-line); overflow: hidden; }
    .bar i { display: block; height: 100%; background: var(--hy-ok); }
    ol { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); margin: 0 0 var(--hy-4); padding: 0; list-style: none; }
    li { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    .head { display: flex; align-items: center; gap: var(--hy-3); width: 100%; min-height: 64px; padding: var(--hy-3) var(--hy-4); border: 0; background: none; color: var(--hy-ink); font: 500 var(--hy-text)/1.4 var(--hy-font); text-align: start; cursor: pointer; }
    .head:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: -3px; }
    .head[aria-expanded=true] { border-bottom: 1px solid var(--hy-line); }
    .no { display: grid; place-items: center; flex: none; width: 36px; height: 36px; border-radius: 50%; background: var(--hy-brand-soft); color: var(--hy-brand-strong); font-weight: 700; }
    .done .no { background: var(--hy-ok-soft); color: var(--hy-ok); }
    .words { flex: 1; min-width: 0; overflow-wrap: anywhere; }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .acts { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); padding: var(--hy-2) var(--hy-4) var(--hy-3); }
    .acts p { flex: 1 1 240px; margin: 0; overflow-wrap: anywhere; }
    section { margin-bottom: var(--hy-4); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    h2 { margin: 0; font-size: var(--hy-text); }
    section p { margin-bottom: var(--hy-3); }
    .answers { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .answered { margin-bottom: var(--hy-4); }
    .answered a { color: var(--hy-brand-strong); }
    em { font-size: var(--hy-text-s); }
  `,
})
export class StartComponent {
  protected readonly api = inject(StartApi);
  private readonly auth = inject(AuthService);
  private readonly asker = inject(AskService);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  protected readonly words = LINES;
  protected readonly view = needView;
  protected readonly day = dateText;
  protected readonly page = signal<StartPage | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly open = signal<StartLineCode | null>(null);

  constructor() { this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.api.page().pipe(takeUntilDestroyed(this.gone)).subscribe({ next: p => { this.page.set(p); this.open.set(firstToDo(p.lines)); }, error: () => this.failed.set(true) });
  }

  protected said(l: CompanyStartLine): string { return l.state === 'DONE' ? LINES[l.code].ready(l.ready) : LINES[l.code].why; }

  protected async rates(): Promise<void> {
    const why = await this.asker.askWhy({ title: 'Taux relus avec le comptable', text: 'HYDRA ne connaît pas la loi à la place de votre comptable. Écrivez comment les taux ont été relus.', why: 'Quand, ou sur quel papier ?', yes: 'Enregistrer' });
    if (why) this.send(this.api.mark('RATES', why), 'Taux relus');
  }

  protected async skip(l: CompanyStartLine): Promise<void> {
    const why = await this.asker.askWhy({ title: LINES[l.code].title, text: 'Votre nom et cette raison restent visibles sur la page.', why: 'Pourquoi rien n\'est à reprendre ?', yes: 'Enregistrer' });
    if (why) this.send(this.api.mark(l.code, why), 'Enregistré');
  }

  /** The amount is read before it is written: it moves the balance of the account, not the income of the company. */
  protected async opening(n: StartNeed): Promise<void> {
    const v = needView(n);
    if (!await this.asker.ask({ title: v.title, text: 'HYDRA écrit une opération « Solde de départ » : ni une recette, ni une dépense. Elle s\'annule comme une autre.', yes: 'Reprendre ce solde' })) return;
    this.send(this.api.opening(n.target!).pipe(switchMap(() => this.api.page())), 'Solde de départ repris');
  }

  protected back(item: string): void { this.send(this.api.unmark(item), 'Remis'); }

  protected home(p: StartPage): void {
    this.send(p.onHome ? this.api.mark('PAGE', 'Rangée de l\'accueil') : this.api.unmark('PAGE'), p.onHome ? 'Rangée : elle reste dans Réglages' : 'Montrée sur l\'accueil');
  }

  /** T207 (D312): the menu is read with the person, so it is read again. */
  protected menu(p: StartPage): void {
    this.send((p.simpleMenu ? this.api.mark('MENU_ALL', 'Toutes les pages montrées') : this.api.unmark('MENU_ALL')).pipe(tap(() => this.auth.check().subscribe())), 'Menu changé');
  }

  protected choose(size: SizeCode): void { this.send(this.api.size(size), 'Taille mise en place'); }

  protected send(call: Observable<StartPage>, done: string): void {
    this.busy.set(true);
    call.pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { this.busy.set(false); this.page.set(p); this.msgs.add({ severity: 'success', summary: done }); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Pas enregistré', detail: serverMessage(e, 'Réessayez dans un instant.') }); },
    });
  }
}
