import { ChangeDetectionStrategy, Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute } from '@angular/router';
import { MessageService } from 'primeng/api';
import { MyActionsService } from '@app/core/services/my-actions.service';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { TabsComponent } from '@app/shared/ui/tabs.component';
import { Trouble, TroubleKind, TroublePage, TrialApi } from './trial.api';
import { KINDS } from './trial-words';

const AT = new Intl.DateTimeFormat('fr-FR', { dateStyle: 'short', timeStyle: 'short', timeZone: 'Africa/Tunis' });

/** T189 (TR8, TR9): what people said of HYDRA, for the gérant. What stops the work is first. */
@Component({
  selector: 'app-troubles',
  imports: [ButtonComponent, EmptyComponent, ErrorComponent, FieldComponent, LoadingComponent, PageComponent, PanelComponent, StatusComponent, TabsComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Les soucis" sub="Ce que vos équipes disent de HYDRA. Triez, répondez : la personne lit votre réponse sous « Un souci ? ».">
      <div action class="acts"><hydra-button icon="document" label="Copier pour le support" (press)="support()" /><hydra-button kind="quiet" icon="back" label="L'essai" link="/essai" /></div>
      <hydra-tabs label="Soucis" [current]="state()" [tabs]="tabs" />
      @if (failed()) { <hydra-error text="Impossible de lire les soucis." (retry)="load()" /> }
      @else if (page(); as p) {
        @for (t of p.items; track t.id) {
          <article>
            <header>
              @let k = kind(t);
              @if (k) { <hydra-status [tone]="k.tone" [label]="k.label" /> } @else { <hydra-status tone="info" label="À trier" /> }
              <strong>{{ t.pageName ?? t.page }}</strong><small>{{ t.by }}, le {{ at(t.at) }}</small>
            </header>
            @if (t.words) { <p>{{ t.words }}</p> }
            @if (t.voice) { <audio controls preload="none" [src]="'/api/troubles/' + t.id + '/voice'" [attr.aria-label]="'La voix de ' + t.by"></audio> }
            @if (t.voiceErased) { <p class="hint">Son supprimé, après le délai choisi par l'entreprise.</p> }
            <small>Page {{ t.page }}, écran {{ t.width ?? '?' }} px, version {{ t.server }}{{ t.front ? ' / ' + t.front : '' }}</small>
            <div class="two">
              <hydra-field label="C'est quoi ?" [for]="'kind-' + t.id"><select class="hy-input" [id]="'kind-' + t.id" #kindOf><option value="">À trier</option>@for (o of kinds; track o.value) { <option [value]="o.value" [selected]="o.value === t.kind">{{ o.label }}</option> }</select></hydra-field>
              <hydra-field label="Votre réponse" [for]="'answer-' + t.id" [optional]="true"><input class="hy-input" [id]="'answer-' + t.id" maxlength="500" [value]="t.answer ?? ''" #answer /></hydra-field>
            </div>
            <div class="acts">
              @if (t.doneAt) { <hydra-button icon="redo" label="Rouvrir" [busy]="busy() === t.id" (press)="save(t, kindOf.value, answer.value, false)" /> }
              @else { <hydra-button kind="main" icon="ok" label="Réglé" [busy]="busy() === t.id" (press)="save(t, kindOf.value, answer.value, true)" />
                <hydra-button label="Enregistrer" [busy]="busy() === t.id" (press)="save(t, kindOf.value, answer.value, false)" /> }
            </div>
          </article>
        } @empty { <hydra-empty icon="ok" [text]="state() === 'DONE' ? 'Aucun souci réglé.' : 'Aucun souci ouvert.'" /> }
        @if (p.total > p.size) { <nav aria-label="Pages"><hydra-button label="Précédent" [disabled]="p.page === 0" (press)="go(p.page - 1)" /><span>{{ p.page + 1 }} / {{ pages(p) }}</span><hydra-button label="Suivant" [disabled]="p.page + 1 >= pages(p)" (press)="go(p.page + 1)" /></nav> }
      } @else { <hydra-loading /> }
    </hydra-page>
    <hydra-panel title="Pour le support" [(open)]="copying">
      <p class="hint">Les chiffres et les noms connus de HYDRA sont retirés. <strong>Relisez avant de copier</strong> : un nom mal écrit peut rester. HYDRA n'envoie rien.</p>
      <textarea class="hy-input" rows="16" aria-label="Texte pour le support" [value]="text()" (input)="text.set($any($event.target).value)"></textarea>
      <hydra-button foot kind="main" icon="document" label="Copier" [disabled]="!text()" why="Rien à copier." (press)="copy()" />
    </hydra-panel>
  `,
  styles: `
    .acts, nav { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); }
    article { display: grid; gap: var(--hy-3); margin-top: var(--hy-3); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    header { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); }
    p { margin: 0; overflow-wrap: anywhere; white-space: pre-line; }
    small, .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); overflow-wrap: anywhere; }
    .hint { margin-bottom: var(--hy-3); }
    audio { width: 100%; max-width: 420px; }
    .two { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(240px, 100%), 1fr)); gap: var(--hy-3); }
    nav { justify-content: center; margin-top: var(--hy-4); }
  `,
})
export class TroublesComponent {
  private readonly api = inject(TrialApi);
  private readonly msgs = inject(MessageService);
  private readonly actions = inject(MyActionsService);
  private readonly gone = inject(DestroyRef);
  protected readonly kinds = KINDS;
  protected readonly tabs = [{ label: 'À lire', link: '/soucis', key: 'OPEN' }, { label: 'Réglés', link: '/soucis', params: { state: 'DONE' }, key: 'DONE' }];
  protected readonly state = signal<'OPEN' | 'DONE'>('OPEN');
  protected readonly page = signal<TroublePage | null>(null);
  protected readonly failed = signal(false);
  protected readonly busy = signal('');
  protected readonly copying = signal(false);
  protected readonly text = signal('');
  private at0 = 0;

  constructor() {
    inject(ActivatedRoute).queryParamMap.pipe(takeUntilDestroyed()).subscribe(q => { this.state.set(q.get('state') === 'DONE' ? 'DONE' : 'OPEN'); this.at0 = 0; this.load(); });
  }

  protected load(): void {
    this.failed.set(false);
    this.api.troubles(this.state(), this.at0).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { if (!p.items.length && p.page > 0) this.go(p.page - 1); else this.page.set(p); }, error: () => this.failed.set(true),
    });
  }

  protected go(page: number): void { this.at0 = page; this.load(); }
  protected pages(p: TroublePage): number { return Math.ceil(p.total / p.size); }
  protected kind(t: Trouble) { return KINDS.find(k => k.value === t.kind); }
  protected at(iso: string): string { return AT.format(new Date(iso)); }

  protected save(t: Trouble, kind: string, answer: string, done: boolean): void {
    if (this.busy()) return;
    this.busy.set(t.id);
    this.api.answer(t.id, (kind || null) as TroubleKind | null, answer.trim() || null, done).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(''); this.msgs.add({ severity: 'success', summary: done ? 'Souci réglé' : 'Enregistré' }); this.actions.changed.update(n => n + 1); this.load(); },
      error: e => { this.busy.set(''); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Essayez encore.') }); },
    });
  }

  protected support(): void {
    this.api.support().pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: s => { this.text.set(s.text); this.copying.set(true); }, error: e => this.msgs.add({ severity: 'error', summary: 'Texte non préparé', detail: serverMessage(e, 'Essayez encore.') }),
    });
  }

  protected async copy(): Promise<void> {
    try { await navigator.clipboard.writeText(this.text()); this.msgs.add({ severity: 'success', summary: 'Texte copié' }); this.copying.set(false); }
    catch { this.msgs.add({ severity: 'error', summary: 'Copie refusée par le navigateur', detail: 'Choisissez le texte, puis copiez-le avec le clavier.' }); }
  }
}
