import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { Project } from '@app/core/models/project.model';
import { FieldComponent } from '@app/shared/forms/field.component';
import { dateText } from '@app/shared/forms/date-text';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { START_NAMES, StartCode, StartFile, StartLine, startLine } from './site-start-words';

/** Above this, the money of the chantier would leave the first screen. */
const FIRST = 3;

/**
 * T62 (docs/modules/project/dossier-de-depart.md): what is still missing on this chantier, for who may complete it. Nothing missing and nothing set aside: nothing on the page.
 * A failure says nothing either: this card helps, it never stands in the way of the dashboard.
 */
@Component({
  selector: 'app-site-start',
  imports: [ButtonComponent, FieldComponent, IconComponent, ListRowComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (file(); as f) {
      @if (lines().length) {
        <section aria-labelledby="st-t">
          <header>
            <h2 id="st-t">Dossier de départ</h2>
            <p>{{ lines().length === 1 ? '1 chose manque' : lines().length + ' choses manquent' }} pour que les chiffres du chantier soient justes.</p>
          </header>
          <ul>
            @for (l of shown(); track l.code) {
              <li>
                <hydra-list-row [icon]="l.icon" [title]="l.title" [detail]="l.detail" [link]="l.link" [params]="l.params" (press)="l.link || edit.emit()" />
                <hydra-button label="Pas nécessaire" kind="quiet" (press)="ask(l)" />
              </li>
            }
          </ul>
          @if (lines().length > first) {
            <hydra-button class="more" kind="quiet" icon="more" [label]="all() ? 'Voir moins' : 'Voir tout (' + lines().length + ')'" (press)="all.set(!all())" />
          }
          @if (done()) { <p class="foot"><hydra-icon name="ok" /> Déjà prêt : {{ done() }}.</p> }
        </section>
      }
      @if (f.skipped.length) {
        <details>
          <summary>Dossier de départ : {{ f.skipped.length === 1 ? '1 ligne jugée' : f.skipped.length + ' lignes jugées' }} pas nécessaire{{ f.skipped.length === 1 ? '' : 's' }}</summary>
          @for (s of f.skipped; track s.code) {
            <p class="skip"><span><strong>{{ names[s.code] }}</strong> : {{ s.reason }} <em>{{ s.by }}, le {{ day(s.on) }}</em></span>
              <hydra-button label="Remettre" icon="redo" kind="quiet" [busy]="busy()" (press)="restore(s.code)" /></p>
          }
        </details>
      }
    }
    <hydra-panel title="Pourquoi ce n'est pas nécessaire ?" kind="window" [(open)]="open" [dirty]="!!reason().trim()">
      <hydra-field [label]="asked() ? names[asked()!] : ''" for="st-why" [error]="error()" help="Votre nom et cette raison restent visibles sur la page.">
        <textarea #w id="st-why" class="hy-input" rows="2" maxlength="300" [value]="reason()" (input)="reason.set(w.value); error.set('')"></textarea>
      </hydra-field>
      <hydra-button foot label="Annuler" (press)="open.set(false)" />
      <hydra-button foot label="Enregistrer" kind="main" icon="ok" [busy]="busy()" (press)="skip()" />
    </hydra-panel>
  `,
  styles: `
    section { margin-bottom: var(--hy-6); border: 1px solid var(--hy-line); border-inline-start: 4px solid var(--hy-wait); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    header { padding: var(--hy-4) var(--hy-4) var(--hy-2); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    p { margin: 0; color: var(--hy-ink-2); }
    ul { margin: 0; padding: 0; list-style: none; }
    li { display: flex; align-items: center; gap: var(--hy-2); padding-inline-end: var(--hy-3); border-bottom: 1px solid var(--hy-line); }
    li hydra-list-row { flex: 1; min-width: 0; border: 0; }
    .more { margin: var(--hy-1) var(--hy-2); }
    .foot { padding: var(--hy-3) var(--hy-4); font-size: var(--hy-text-s); }
    .foot hydra-icon { color: var(--hy-ok); }
    details { margin-bottom: var(--hy-6); color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    summary { display: flex; align-items: center; min-height: var(--hy-touch); cursor: pointer; text-decoration: underline; }
    summary:focus-visible { outline: 3px solid var(--hy-focus); }
    .skip { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-1) var(--hy-3); }
    .skip span { flex: 1 1 240px; overflow-wrap: anywhere; }
    @media (max-width: 640px) {
      li { flex-direction: column; align-items: stretch; gap: 0; padding: 0 0 var(--hy-1); }
      li hydra-button { align-self: flex-start; margin-inline-start: calc(40px + var(--hy-3)); }
    }
  `,
})
export class SiteStartComponent {
  private readonly http = inject(HttpClient);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);
  /** Read again when the chantier changes. */
  readonly site = input.required<Project>();
  /** The form of the chantier is asked for. */
  readonly edit = output<void>();

  protected readonly first = FIRST;
  protected readonly names = START_NAMES;
  protected readonly day = dateText;
  protected readonly file = signal<StartFile | null>(null);
  protected readonly all = signal(false);
  protected readonly open = signal(false);
  protected readonly asked = signal<StartCode | null>(null);
  protected readonly reason = signal('');
  protected readonly error = signal('');
  protected readonly busy = signal(false);
  protected readonly lines = computed(() => {
    const missing = this.file()?.missing ?? [], priced = !missing.some(m => m.code === 'BORDEREAU');
    return missing.map(m => startLine(m, this.site().id, this.site().name, priced));
  });
  protected readonly shown = computed(() => this.all() ? this.lines() : this.lines().slice(0, FIRST));
  protected readonly done = computed(() => (this.file()?.done ?? []).map(c => START_NAMES[c].toLowerCase()).join(', '));

  constructor() {
    effect(() => { this.site(); untracked(() => this.load()); });
  }

  protected ask(l: StartLine): void {
    this.asked.set(l.code);
    this.reason.set('');
    this.error.set('');
    this.open.set(true);
  }

  protected skip(): void {
    const reason = this.reason().trim();
    if (reason.length < 3) { this.error.set('Écrivez la raison en quelques mots.'); return; }
    this.send(this.http.put<StartFile>(this.url(this.asked()!), { reason }));
  }

  protected restore(code: StartCode): void { this.send(this.http.delete<StartFile>(this.url(code))); }

  private send(call: Observable<StartFile>): void {
    this.busy.set(true);
    call.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: f => { this.busy.set(false); this.open.set(false); this.file.set(f); },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.msgs.add({ severity: 'error', summary: 'Pas enregistré', detail: e.error?.message ?? 'Réessayez dans un instant.' });
      },
    });
  }

  private load(): void {
    const id = this.site().id;
    this.http.get<StartFile>(`/api/projects/${id}/start`).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: f => { if (id === this.site().id) this.file.set(f); },
      error: () => this.file.set(null),
    });
  }

  private url(code: StartCode): string { return `/api/projects/${this.site().id}/start/${code}/skip`; }
}
