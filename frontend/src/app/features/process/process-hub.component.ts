import { ChangeDetectionStrategy, Component, OnInit, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { ProcessService } from '@app/core/services/process.service';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { TemplateDetail } from '@app/core/models/process.model';
import { roleVisual } from '@app/shared/process-visual';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { StatusComponent } from '@app/shared/ui/status.component';

/**
 * « Processus »: the approval circuits. T34: whoever may not manage models reads only the active ones
 * (/api/processes/templates/active) and can launch them; managing stays with PROCESS_ADMIN.
 */
@Component({
  selector: 'app-process-hub',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [PageComponent, ButtonComponent, ListRowComponent, StatusComponent, EmptyComponent, ErrorComponent],
  template: `
    <hydra-page title="Processus" sub="Les circuits d'approbation : paiement, achat, sous-traitance, réception">
      @if (canBuild) {
        <hydra-button action label="Créer un processus" icon="add" kind="main" link="/processes/builder" />
      }

      <ul class="go">
        <li><hydra-list-row title="Mes actions" detail="Vos étapes en attente" icon="todo" link="/mes-actions" /></li>
        <li><hydra-list-row title="Lancer un processus" detail="Démarrer un circuit sur un chantier" icon="send" link="/processes/start" /></li>
        @if (canBuild) {
          <li><hydra-list-row title="Constructeur" detail="Créer ou modifier un modèle" icon="settings" link="/processes/builder" /></li>
        }
      </ul>

      @if (canBuild && ready().length) {
        <h2>Modèles prêts à copier</h2>
        <ul class="ready">
          @for (t of ready(); track t.id) {
            <li>
              <span>{{ t.name }}</span>
              <hydra-button label="Utiliser" icon="add" [busy]="copyingId() === t.id" (press)="use(t)" />
            </li>
          }
        </ul>
      }

      <h2>{{ canManage ? 'Modèles' : 'Modèles que vous pouvez lancer' }}</h2>
      @if (loading()) {
        <p class="wait">Chargement…</p>
      } @else if (failed()) {
        <hydra-error text="Impossible de charger les processus." (retry)="load()" />
      } @else if (!templates().length) {
        <hydra-empty text="Aucun processus pour l'instant." />
      } @else {
        <div class="cards">
          @for (t of templates(); track t.id) {
            <article [class.off]="!t.active">
              <header>
                <h3>{{ t.name }}</h3>
                @if (canManage) {
                  <hydra-status [tone]="t.active ? 'ok' : 'off'" [label]="t.active ? 'Actif' : 'Inactif'" />
                }
              </header>
              @if (t.description) { <p class="desc">{{ t.description }}</p> }
              <ol>
                @for (s of t.steps; track s.id) {
                  <li><span>{{ s.name }}</span><small>{{ who(s.assigneeRole) }}</small></li>
                } @empty {
                  <li class="none">Aucune étape</li>
                }
              </ol>
              <footer>
                @if (canBuild) {
                  <hydra-button label="Modifier" icon="sign" kind="quiet" [link]="'/processes/builder/' + t.id" />
                }
                @if (t.active) {
                  <hydra-button label="Lancer" icon="send" link="/processes/start" [params]="{ template: t.key }" />
                }
              </footer>
            </article>
          }
        </div>
      }
    </hydra-page>
  `,
  styles: `
    h2 { margin: var(--hy-6) 0 var(--hy-2); font-size: var(--hy-text-l); }
    ul { margin: 0; padding: 0; list-style: none; }
    .go, .ready { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    .go li + li, .ready li + li { border-top: 1px solid var(--hy-line); }
    .ready li { display: flex; align-items: center; justify-content: space-between; gap: var(--hy-3); padding: var(--hy-2) var(--hy-4); }
    .wait { color: var(--hy-ink-2); }
    .cards { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(100%, 340px), 1fr)); gap: var(--hy-4); }
    article { display: grid; gap: var(--hy-3); align-content: start; padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    article.off { color: var(--hy-ink-2); }
    header { display: flex; align-items: start; justify-content: space-between; gap: var(--hy-2); }
    h3 { margin: 0; font-size: var(--hy-text-m); overflow-wrap: anywhere; }
    .desc { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    ol { display: grid; gap: var(--hy-1); margin: 0; padding-left: var(--hy-5); list-style: decimal; }
    ol li::marker { color: var(--hy-ink-2); font-variant-numeric: tabular-nums; }
    ol small { color: var(--hy-ink-2); font-size: var(--hy-text-s); display: block; }
    ol .none { list-style: none; margin-left: calc(-1 * var(--hy-5)); color: var(--hy-ink-2); }
    footer { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: var(--hy-2); }
  `,
})
export class ProcessHubComponent implements OnInit {
  private readonly processes = inject(ProcessService);
  private readonly msgs = inject(MessageService);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);

  /** The builder pages are opened by the owner only (ownerGuard on /processes/builder). */
  protected readonly canBuild = this.auth.me()?.isOwner === true;
  /** All models, inactive ones included: the right to manage them. */
  protected readonly canManage = this.auth.can(PERM.PROCESS_ADMIN);

  protected readonly templates = signal<TemplateDetail[]>([]);
  protected readonly loading = signal(true);
  protected readonly failed = signal(false);
  protected readonly copyingId = signal<string | null>(null);
  /** System models (no company) for payments: a starting point to copy. */
  protected readonly ready = computed(() => this.templates().filter(t => !t.orgId && t.subjectType === 'CASH_PAYMENT'));

  ngOnInit(): void { this.load(); }

  load(): void {
    this.loading.set(true);
    this.failed.set(false);
    (this.canManage ? this.processes.listTemplatesAdmin() : this.processes.listTemplatesActive()).subscribe({
      next: list => { this.templates.set(list ?? []); this.loading.set(false); },
      error: () => { this.templates.set([]); this.failed.set(true); this.loading.set(false); },
    });
  }

  protected who(role: string | null | undefined): string { return roleVisual(role).label; }

  protected use(t: TemplateDetail): void {
    this.copyingId.set(t.id);
    this.processes.copyTemplate(t.id).subscribe(copy => {
      this.copyingId.set(null);
      if (copy?.id) {
        this.msgs.add({ severity: 'success', summary: 'Modèle copié', detail: 'Personnalisez votre copie' });
        this.router.navigate(['/processes/builder', copy.id]);
      }
    });
  }
}
