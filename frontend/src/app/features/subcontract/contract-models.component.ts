import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { ModelsPage, TextApi, TextModel, TextSetting } from './text.api';

interface Typed { label: string; title: string; body: string; titleAr: string; bodyAr: string }
const EMPTY: Typed = { label: '', title: 'Contrat de sous-traitance n° {contrat}', body: '', titleAr: '', bodyAr: '' };

/** T179 (CM1, CM3, CM7, CM8) « Qu'est-ce que notre société écrit toujours ? »: the contract texts of the company, one version after the other. */
@Component({
  selector: 'app-contract-models',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="editing() ? editing()!.label : adding() ? 'Nouveau modèle' : 'Modèles de contrat'" [(open)]="open" [dirty]="dirty()">
      @if (page(); as p) {
        <div class="form">
          @if (editing() || adding()) {
            @if (editing(); as m) {
              @if (m.starting) { <p class="wait">Texte de départ HYDRA, à faire lire par votre avocat. Ces mots sont sur chaque page tant que personne n'a dit qu'il l'a lu.</p> }
              @if (m.now.lawyerOn) { <p class="hint">Lu par votre avocat le {{ day(m.now.lawyerOn) }}, dit par {{ m.now.lawyerBy }}.</p> }
              @else if (p.canWrite && !dirty()) {
                <div class="lawyer"><hydra-field label="Votre avocat l'a lu le" for="cm-law"><hydra-date-input inputId="cm-law" [value]="read()" (valueChange)="read.set($event)" /></hydra-field>
                  <hydra-button icon="ok" [label]="'Il a lu la version ' + m.now.number" [disabled]="!read()" why="Choisissez le jour de sa lecture." [busy]="busy()" (press)="lawyer(m)" /></div>
              }
              @if (m.used) { <p class="hint">{{ m.used === 1 ? '1 contrat a été fait' : m.used + ' contrats ont été faits' }} avec ce modèle. Changer le modèle ne change pas {{ m.used === 1 ? 'ce contrat' : 'ces contrats' }}.</p> }
              @if (m.figures.length && !dirty()) { <p class="wait">Un nombre est écrit dans le texte : {{ m.figures.join(', ') }}. S'il doit suivre le contrat, mettez un mot entre {{ '{' }} {{ '}' }}.</p> }
            }
            <hydra-field label="Nom du modèle" for="cm-label"><input #l id="cm-label" class="hy-input" maxlength="80" [readOnly]="!p.canWrite" [value]="typed().label" (input)="put({ label: l.value })" /></hydra-field>
            <div class="langs" role="group" aria-label="Langue du texte">
              <button type="button" [class.on]="!arabic()" [attr.aria-pressed]="!arabic()" (click)="arabic.set(false)">Français</button>
              <button type="button" [class.on]="arabic()" [attr.aria-pressed]="arabic()" (click)="arabic.set(true)">العربية</button>
            </div>
            @if (!arabic()) {
              <hydra-field label="Titre" for="cm-title"><input #t id="cm-title" class="hy-input" maxlength="200" [readOnly]="!p.canWrite" [value]="typed().title" (input)="put({ title: t.value })" /></hydra-field>
              <hydra-field label="Texte" for="cm-body" help="Une ligne vide sépare deux paragraphes."><textarea #b id="cm-body" class="hy-input" rows="18" maxlength="40000" [readOnly]="!p.canWrite" [value]="typed().body" (input)="put({ body: b.value })"></textarea></hydra-field>
            } @else {
              <hydra-field label="Titre en arabe" for="cm-title-ar" [optional]="true"><input #ta id="cm-title-ar" class="hy-input" dir="rtl" lang="ar" maxlength="200" [readOnly]="!p.canWrite" [value]="typed().titleAr" (input)="put({ titleAr: ta.value })" /></hydra-field>
              <hydra-field label="Texte en arabe" for="cm-body-ar" [optional]="true" help="Les mots entre { } sont les mêmes qu'en français."><textarea #ba id="cm-body-ar" class="hy-input" dir="rtl" lang="ar" rows="18" maxlength="40000" [readOnly]="!p.canWrite" [value]="typed().bodyAr" (input)="put({ bodyAr: ba.value })"></textarea></hydra-field>
            }
            <details><summary>Les mots que HYDRA remplit</summary><p class="hint">{{ p.places.join(' ') }}</p>
              <p class="hint">Quand un contrat ne dit rien sur un mot, son paragraphe part du texte. {{ '{n}' }} numérote les articles.</p></details>
          } @else {
            <p class="hint">Un contrat se remplit avec un de ces textes. Changer un texte fait une nouvelle version : les contrats déjà faits gardent le leur.</p>
            <ul>
              @for (m of p.models; track m.id) {
                <li [class.off]="!m.active"><span><strong>{{ m.label }}</strong><small>Version {{ m.now.number }}{{ m.now.bodyAr ? ', français et arabe' : ', français' }}{{ m.used ? ', ' + (m.used === 1 ? '1 contrat' : m.used + ' contrats') : '' }}</small>
                  <small [class.wait]="m.starting">{{ !m.active ? 'Plus proposé' : m.starting ? 'À faire lire par votre avocat' : m.now.lawyerOn ? 'Lu par votre avocat' : 'Écrit par votre société' }}</small></span>
                  <span class="acts">
                    @if (p.canWrite) { <hydra-button kind="quiet" [label]="m.active ? 'Ne plus proposer' : 'Proposer'" [busy]="busy()" (press)="run(api.active(m.id, !m.active), m.active ? 'Plus proposé' : 'Proposé de nouveau')" /> }
                    <hydra-button icon="open" label="Ouvrir" (press)="pick(m)" /></span></li>
              }
            </ul>
            @if (p.canWrite) {
              <hydra-button icon="add" label="Nouveau modèle" (press)="add()" />
              <div class="two">
                <hydra-field label="Langue proposée d'abord" for="cm-lang" help="Elle change pour chaque contrat."><select #g id="cm-lang" class="hy-input" (change)="set(p, { lang: $any(g.value) })">
                  <option value="FR" [selected]="p.setting.lang === 'FR'">Français</option><option value="AR" [selected]="p.setting.lang === 'AR'">Arabe</option><option value="BOTH" [selected]="p.setting.lang === 'BOTH'">Les deux</option></select></hydra-field>
                <hydra-field label="Avec les deux, lequel compte ?" for="cm-counts"><select #c id="cm-counts" class="hy-input" (change)="set(p, { counts: $any(c.value) })">
                  <option value="FR" [selected]="p.setting.counts === 'FR'">Le français</option><option value="AR" [selected]="p.setting.counts === 'AR'">L'arabe</option></select></hydra-field>
              </div>
            }
          }
        </div>
        @if (editing() || adding()) {
          <div foot class="acts">
            @if (p.canWrite) { <hydra-button kind="main" icon="ok" [label]="adding() ? 'Ajouter le modèle' : 'Enregistrer la version ' + (editing()!.now.number + 1)" [disabled]="!ok() || !dirty()" [why]="ok() ? 'Changez le texte pour faire une version.' : 'Écrivez le nom, le titre et le texte, dans chaque langue commencée.'" [busy]="busy()" (press)="save()" /> }
            <hydra-button icon="back" label="Retour aux modèles" (press)="back()" />
          </div>
        }
      }
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .form > hydra-button { justify-self: start; }
    p, ul { margin: 0; }
    ul { display: grid; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: var(--hy-1) var(--hy-3); padding: var(--hy-2) 0; border-bottom: 1px solid var(--hy-line); }
    li.off strong { color: var(--hy-ink-2); }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .hint { color: var(--hy-ink-2); overflow-wrap: anywhere; }
    .wait { color: var(--hy-wait); font-weight: 600; }
    .two { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--hy-3); align-items: start; }
    .langs, .acts, .lawyer { display: flex; flex-wrap: wrap; gap: var(--hy-2); align-items: end; }
    .langs button { min-height: var(--hy-touch); padding: 0 var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: inherit; cursor: pointer; }
    .langs .on { border-color: var(--hy-brand); color: var(--hy-brand); font-weight: 600; }
    summary { min-height: var(--hy-touch); display: flex; align-items: center; color: var(--hy-brand-strong); cursor: pointer; }
  `,
})
export class ContractModelsComponent {
  protected readonly api = inject(TextApi);
  private readonly msgs = inject(MessageService);
  protected readonly day = dateText;
  protected readonly open = signal(false);
  protected readonly page = signal<ModelsPage | null>(null);
  protected readonly editing = signal<TextModel | null>(null);
  protected readonly adding = signal(false);
  protected readonly typed = signal<Typed>(EMPTY);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly arabic = signal(false);
  protected readonly read = signal('');
  protected readonly ok = computed(() => { const t = this.typed(); return [t.label, t.title, t.body].every(x => x.trim().length > 1) && !t.titleAr.trim() === !t.bodyAr.trim(); });

  show(): void {
    this.back();
    this.api.page().subscribe({ next: p => { this.page.set(p); this.open.set(true); }, error: () => this.msgs.add({ severity: 'error', summary: 'Lecture impossible', detail: 'Réessayez dans un instant.' }) });
  }

  protected put(p: Partial<Typed>): void { this.typed.update(t => ({ ...t, ...p })); this.dirty.set(true); }
  protected back(): void { this.editing.set(null); this.adding.set(false); this.dirty.set(false); }
  protected add(): void { this.typed.set(EMPTY); this.arabic.set(false); this.dirty.set(false); this.adding.set(true); }

  protected pick(m: TextModel): void {
    this.typed.set({ label: m.label, title: m.now.title, body: m.now.body, titleAr: m.now.titleAr ?? '', bodyAr: m.now.bodyAr ?? '' });
    this.arabic.set(false);
    this.dirty.set(false);
    this.read.set('');
    this.editing.set(m);
  }

  protected save(): void {
    const t = this.typed(), m = this.editing();
    this.run(this.api.save(m?.id ?? null, { label: t.label.trim(), title: t.title.trim(), body: t.body.trim(), titleAr: t.titleAr.trim() || null, bodyAr: t.bodyAr.trim() || null, number: m?.now.number ?? null }),
      m ? 'Version ' + (m.now.number + 1) + ' enregistrée' : 'Modèle ajouté', () => this.back());
  }

  protected lawyer(m: TextModel): void { this.run(this.api.lawyer(m.id, this.read(), m.now.number), 'Noté : votre avocat l\'a lu', () => this.pick(this.page()!.models.find(x => x.id === m.id)!)); }
  protected set(p: ModelsPage, s: Partial<TextSetting>): void { this.run(this.api.setting({ ...p.setting, ...s }), 'Réglage enregistré'); }

  protected run(call: Observable<ModelsPage>, done: string, then?: () => void): void {
    if (this.busy()) return;
    this.busy.set(true);
    call.subscribe({
      next: p => { this.busy.set(false); this.page.set(p); then?.(); this.msgs.add({ severity: 'success', summary: done }); },
      error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non enregistré', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }
}
