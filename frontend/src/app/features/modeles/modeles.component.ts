import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { ChoiceComponent } from '@app/shared/forms/choice.component';
import { ControlPointsComponent } from '@app/shared/control-points.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { StretchComponent } from '@app/shared/forms/stretch.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { PaperComponent } from '@app/shared/forms/paper.component';
import { PhotosComponent } from '@app/shared/forms/photos.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { NumberInputComponent } from '@app/shared/forms/number-input.component';
import { PickComponent } from '@app/shared/forms/pick.component';
import { TreeGridComponent, TreeRow } from '@app/shared/list/tree-grid.component';
import { MessageService } from 'primeng/api';
import { AlertComponent } from '@app/shared/ui/alert.component';
import { BarComponent, BarPart } from '@app/shared/ui/bar.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PeekComponent } from '@app/shared/ui/peek.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { ICONS, IconName } from '@app/shared/ui/icons';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { NextComponent, NextLine } from '@app/shared/ui/next.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { TabGroupsComponent } from '@app/shared/ui/tab-groups.component';
import { TabsComponent } from '@app/shared/ui/tabs.component';
import { ArabicComponent } from '@app/shared/ui/arabic.component';

/**
 * « Modèles »: every shared component in each of its states, with invented data (FV-08). Address /modeles.
 * Development only: the route is not in the version people use (`app.routes.ts`).
 */
@Component({
  selector: 'app-modeles',
  imports: [ArabicComponent, AlertComponent, BarComponent, LoadingComponent, PeekComponent, PhotosComponent, ButtonComponent, ChoiceComponent, ControlPointsComponent, DateInputComponent, EmptyComponent, ErrorComponent, FieldComponent, StretchComponent, FileInputComponent, PaperComponent, IconComponent, ListRowComponent,
    MoneyComponent, MoneyInputComponent, NextComponent, NumberInputComponent, PageComponent, PanelComponent, PickComponent, StatusComponent, TabGroupsComponent, TabsComponent, TreeGridComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Modèles" sub="Les pièces de HYDRA, dans tous leurs états.">
      <hydra-button action kind="main" icon="add" label="Ouvrir le panneau" (press)="open.set(true)" />

      <h2>Couleur principale</h2>
      <div class="line">@for (s of steps; track s) { <span class="swatch" [style.background]="'var(--hy-brand' + s + ')'"></span> }</div>

      <h2>Onglets</h2>
      <hydra-tab-groups label="Exemple de groupes" current="Chaque jour" [groups]="[{ label: 'Chaque jour', link: '/modeles' }, { label: 'Contrôler', link: '/' }]" />
      <hydra-tabs label="Exemple" current="/modeles" [tabs]="[{ label: 'Opérations', link: '/modeles' }, { label: 'Factures', link: '/' }]" [more]="[{ label: 'Contrôle', link: '/controle' }]" />

      <h2>Petites fenêtres</h2>
      <div class="line">
        <hydra-button label="Ouvrir une fenêtre" (press)="window.set(true)" />
        <hydra-button label="Poser une question" (press)="question()" />
        @if (answer()) { <span role="status">Réponse : {{ answer() }}</span> }
      </div>

      <h2>Messages</h2>
      <div class="form">
        <hydra-alert tone="bad" title="Paiement refusé" text="La caisse n'a pas assez d'argent. Choisissez une autre source." [closable]="true" />
        <hydra-alert tone="wait" title="Papier manquant" text="Ajoutez la photo de la facture." />
        <hydra-alert tone="info" title="Mois clôturé" text="Ce mois ne change plus." /><hydra-alert tone="ok" title="Payé" />
        <div class="line"><hydra-button label="Une erreur" (press)="failed()" />
          <hydra-button label="Une réussite" (press)="done()" /></div>
      </div>

      <h2>Où on en est, détail, attente</h2>
      <div class="form">
        <hydra-bar label="Facture" [parts]="parts" />
        <div class="line"><span>Facture FA-7</span><hydra-peek label="Détail"><hydra-bar label="Facture FA-7" [parts]="parts" /></hydra-peek></div>
        <div class="card"><hydra-loading [lines]="2" /></div>
      </div>

      <h2>Boutons</h2>
      <div class="line">
        <hydra-button kind="main" icon="pay" label="Payer" /><hydra-button icon="export" label="Exporter Excel" />
        <hydra-button kind="danger" label="Annuler le bon" /><hydra-button kind="quiet" label="Voir tout" />
        <hydra-button kind="main" label="Envoi en cours" [busy]="true" /><hydra-button label="Pas autorisé" [disabled]="true" />
      </div>

      <h2>États</h2>
      <div class="line">
        <hydra-status tone="ok" label="Validé" /><hydra-status tone="wait" label="Chez le gérant" />
        <hydra-status tone="bad" label="En retard de 3 j" /><hydra-status tone="info" label="Reste à payer" /><hydra-status tone="off" label="Archivé" />
      </div>

      <h2>Mots en arabe</h2>
      <p>Sous le mot français, quand la personne l'a demandé dans son menu, en haut à droite.</p>
      <div class="line"><span>Fiche du jour<hydra-ar of="Fiche du jour" /></span><hydra-button label="Enregistrer" /></div>

      <h2>Montants</h2>
      <div class="line">
        <hydra-money [value]="12345.678" [unit]="true" /><hydra-money [value]="-250.5" /><hydra-money [value]="80" [signed]="true" />
        <hydra-money [value]="null" />
      </div>

      <h2>Lignes</h2>
      <div class="card">
        <hydra-list-row icon="pay" title="Factures à payer cette semaine" detail="Dont 1 en retard" [count]="4" />
        <hydra-list-row icon="bank" title="Lignes de banque à expliquer" [count]="3" />
      </div>

      <h2>Tableau en arbre</h2>
      <hydra-tree-grid label="Exemple" nameLabel="Chantier, nature" [rows]="tree" />

      <h2>Champs</h2>
      <div class="form">
        <hydra-choice label="Type" [options]="types" [(value)]="type" />
        <hydra-field label="Montant" for="m-a"><hydra-money-input inputId="m-a" [big]="true" [value]="1250.5" /></hydra-field>
        <hydra-field label="Montant" for="m-b" error="Saisissez le montant."><hydra-money-input inputId="m-b" [invalid]="true" /></hydra-field>
        <hydra-field label="Quantité" for="m-q"><hydra-number-input inputId="m-q" [value]="2.5" /></hydra-field>
        <hydra-field label="Chantier" for="m-c" origin="Chantier de cette caisse">
          <hydra-pick inputId="m-c" remember="modele" [options]="sites" [chosen]="site()" (picked)="site.set($event?.label ?? '')" /></hydra-field>
        <hydra-field label="Date" for="m-e"><hydra-date-input inputId="m-e" quick="past" value="2026-02-03" /></hydra-field>
        <hydra-field label="Échéance" for="m-g"><hydra-date-input inputId="m-g" quick="due" /></hydra-field>
        <hydra-field label="Désignation" for="m-d" [optional]="true" help="Ce qui sera écrit sur le bon."><input id="m-d" class="hy-input" /></hydra-field>
        <hydra-stretch inputId="m-w" [lines]="places" />
        <hydra-field label="Justificatif" for="m-f" [optional]="true"><hydra-file-input inputId="m-f" /></hydra-field>
        <hydra-paper inputId="m-paper" [canWrite]="true" />
        <hydra-photos hint="facultatives" />
        <hydra-control-points [points]="points" />
        <hydra-next [lines]="next" /><hydra-next [lines]="[]" />
      </div>

      <h2>Vide et erreur</h2>
      <div class="card"><hydra-empty text="Aucune facture à payer." action="Nouvelle facture" /></div>
      <hydra-error text="Impossible de charger les factures." />

      <h2>Icônes</h2>
      <div class="line">@for (i of icons; track i) { <span class="icon"><hydra-icon [name]="i" />{{ i }}</span> }</div>
    </hydra-page>

    <hydra-panel title="Panneau avec une saisie" [(open)]="open" [dirty]="true">
      <p>Fermez-le : il demande avant de perdre la saisie.</p>
      <hydra-button label="Une erreur" (press)="failed()" />
      <hydra-button foot kind="main" label="Enregistrer" (press)="open.set(false)" />
    </hydra-panel>

    <hydra-panel kind="window" title="Petite fenêtre" [(open)]="window">
      <hydra-field label="Nom court" for="m-w"><input id="m-w" class="hy-input" /></hydra-field>
      <hydra-button foot kind="quiet" label="Annuler" (press)="window.set(false)" />
      <hydra-button foot kind="main" icon="add" label="Ajouter" (press)="window.set(false)" />
    </hydra-panel>
  `,
  styles: `
    :host { display: block; padding: var(--hy-5); }
    h2 { margin: var(--hy-5) 0 var(--hy-3); font-size: var(--hy-text-l); }
    .line { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); }
    .card { margin-bottom: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    .form { display: grid; gap: var(--hy-4); max-width: 560px; }
    .swatch { width: 56px; height: 40px; border-radius: var(--hy-r-s); border: 1px solid var(--hy-line); }
    .icon { display: inline-flex; align-items: center; gap: var(--hy-2); min-width: 120px; }
  `,
})
export class ModelesComponent {
  protected readonly places = [{ id: 'l1', name: 'T1', steps: ['Tranchée', 'Pose'], points: [{ label: 'P1', pk: 0 }, { label: 'P2', pk: 100 }], seen: [{ lineId: 'l1', step: 'Pose', fromPk: 0, toPk: 60 }] }];
  protected readonly tree: TreeRow[] = [
    { key: 'a', level: 1, kind: 'node', label: 'Sorties', amount: 1000, proven: 80, count: 4, todo: 1, open: true },
    { key: 'b', level: 2, kind: 'node', label: 'PRJ-A', amount: 996, share: 99.6, proven: 80, count: 3, todo: 1, open: true },
    { key: 'c', level: 3, kind: 'line', label: 'Ciment', sub: '03/02/2026 · OP-1', amount: 200, todo: 1, look: { label: 'Sans preuve', tone: 'wait' } },
    { key: 'd', level: 3, kind: 'more', label: 'Voir plus (2 restants)' }, { key: 'e', level: 3, kind: 'failed', label: 'Impossible de charger. Réessayer' },
    { key: 'f', level: 2, kind: 'node', label: 'PRJ-B', amount: 4, share: .4, proven: 100, count: 1, todo: 0, open: true, busy: true },
  ];
  private readonly asker = inject(AskService);
  private readonly messages = inject(MessageService);
  protected readonly parts: BarPart[] = [{ label: 'Payé', value: 6000, tone: 'done' }, { label: 'En validation', value: 1500, tone: 'doing' }, { label: 'Reste à payer', value: 2500, tone: 'left' }];
  protected failed(): void { this.messages.add({ severity: 'error', summary: 'Paiement refusé', detail: 'La caisse n\'a pas assez d\'argent.' }); }
  protected done(): void { this.messages.add({ severity: 'success', summary: 'Payé', detail: 'Le bon est classé.' }); }
  protected readonly steps = ['-50', '-100', '-200', '-300', '-400', '-500', '-600', '', '-800', '-900', '-950'];
  protected readonly open = signal(false);
  protected readonly window = signal(false);
  protected readonly answer = signal('');
  protected readonly type = signal('OUT');
  protected readonly types = [{ value: 'OUT', label: 'Payer', icon: 'pay' as const }, { value: 'IN', label: 'Encaisser', icon: 'receive' as const }];
  protected readonly site = signal('PRJ-A');
  protected readonly sites = [{ id: '1', label: 'PRJ-A' }, { id: '2', label: 'PRJ-B', detail: 'Réservoir' }];
  protected readonly points = [{ code: 'A', mode: 'WARN' as const, label: 'Essai', text: 'Un PV manque.' }, { code: 'B', mode: 'REASON' as const, label: 'Quantité', text: '400 au lieu de 380.' }];
  protected readonly next: NextLine[] = [{ level: 'INFO', icon: 'approve', text: 'À approuver par : Visa finance (MO-A).' },
    { level: 'WARN', icon: 'late', text: 'Même montant il y a 4 jours.' }, { level: 'BLOCK', icon: 'month', text: 'Le mois est clôturé.' }];
  protected readonly icons = Object.keys(ICONS) as IconName[];

  protected async question(): Promise<void> {
    const yes = await this.asker.ask({ title: 'Archiver PRJ-A ?', text: 'Il quitte les listes et reste dans l\'historique.', yes: 'Oui, archiver', danger: true });
    this.answer.set(yes ? 'oui' : 'non');
  }
}
