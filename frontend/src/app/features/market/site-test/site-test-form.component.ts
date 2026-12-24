import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, Injector, afterNextRender, computed, inject, output, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subscription, concat, defer, last, switchMap, tap } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { addDays, num, qty, todayInTunis } from '@app/features/field/site-day-words';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { compressImage } from '@app/shared/image-compress';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { NewSiteTest, SiteTest, SiteTestApi, TestChoice, TestMeasure, TestStart } from './site-test.api';
import { isOutside, limitText } from './site-test-words';

const MAX_FILES = 5, LAST_SITE = 'hydra.essai-chantier.chantier';
type Sure = '' | 'twin' | 'outside';

/** T123 (EC1 to EC4) « Noter un essai »: the photo of the instrument, what was measured, and the result, or the day it is expected. */
@Component({
  selector: 'app-site-test-form',
  imports: [ButtonComponent, ChoiceComponent, DateInputComponent, FieldComponent, IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="old()?.state === 'WAITING_RESULT' ? 'Écrire le résultat' : old() ? 'Corriger l\\'essai' : 'Noter un essai'" [(open)]="open" [dirty]="dirty()">
      <div class="form" (input)="dirty.set(true)">
        <div class="two">
          <hydra-field label="Chantier" for="st-site">
            @if (old(); as o) { <input id="st-site" class="hy-input" [value]="o.projectName" disabled /> } @else {
              <select id="st-site" class="hy-input" (change)="site.set($any($event.target).value); load()">
                @if (!site()) { <option value="">Choisir…</option> }
                @for (s of sites(); track s.id) { <option [value]="s.id" [selected]="s.id === site()">{{ s.label }}</option> }
              </select> }
          </hydra-field>
          <hydra-field label="Jour de l'essai" for="st-day"><hydra-date-input inputId="st-day" [value]="day()" (valueChange)="day.set($event)" /></hydra-field>
        </div>
        @if (start(); as s) {
          @if (!s.articles.length) { <p class="bad" role="alert"><hydra-icon name="info" /> Ce chantier n'a pas de bordereau actif. Demandez au bureau de l'activer.</p> } @else {
          @if (!old() || canAdd()) {
            <section>
              <h3>Photo <small>{{ old() ? 'ajoutez-en une nouvelle si la première ne montre pas tout' : needPhoto() ? 'obligatoire : l\\'appareil de mesure, l\\'échantillon ou le PV signé' : 'facultative' }}</small></h3>
              <div class="pick">
                <label><input type="file" accept="image/*" capture="environment" (change)="pick($event)" /><hydra-icon name="photo" /> Prendre une photo</label>
                <label><input type="file" accept="image/jpeg,image/png,image/webp,application/pdf" multiple (change)="pick($event)" /><hydra-icon name="upload" /> Choisir</label>
              </div>
              @for (f of files(); track f.name + $index; let i = $index) {
                <p class="file"><span>{{ f.name }}</span><hydra-button kind="quiet" icon="close" label="Retirer" (press)="dropFile(i)" /></p>
              }
            </section>
          }
          <hydra-field label="Article du bordereau" for="st-article">
            <select id="st-article" class="hy-input" (change)="pickArticle($any($event.target).value)">
              <option value="" [selected]="!article()">Choisir…</option>
              @for (a of s.articles; track a.id) { <option [value]="a.id" [selected]="article() === a.id">{{ a.label }}</option> }
            </select>
          </hydra-field>
          <hydra-field label="Essai" for="st-kind" [help]="asked().length ? 'Les essais que cet article demande sont en premier.' : ''">
            <select id="st-kind" class="hy-input" (change)="kind.set($any($event.target).value); dirty.set(true)">
              <option value="" [selected]="!kind()">Choisir…</option>
              @for (k of kinds(); track k.id) { <option [value]="k.id" [selected]="kind() === k.id">{{ k.label }}</option> }
            </select>
          </hydra-field>
          @if (measures().length) {
            <section>
              <h3>Mesures <small>ce que montre l'appareil</small></h3>
              <div class="two">
                @for (m of measures(); track m.id) {
                  <hydra-field [label]="m.label + (m.unit ? ' (' + m.unit + ')' : '')" [for]="'st-m-' + m.id" [help]="limit(m)" [error]="outside(m) ? 'Hors limite. ' + limit(m) : ''">
                    <input #v [id]="'st-m-' + m.id" class="hy-input num" inputmode="decimal" [value]="values()[m.id!] ?? ''" (input)="put(m.id!, v.value)" /></hydra-field>
                }
              </div>
            </section>
          }
          <section>
            <h3>Résultat</h3>
            <hydra-choice label="Résultat" [options]="results" [value]="result()" (valueChange)="result.set($event); dirty.set(true)" />
            @if (result() === 'wait') {
              <hydra-field label="Réponse attendue le" for="st-due" help="HYDRA vous le rappellera ce jour-là."><hydra-date-input inputId="st-due" [value]="due() || expected()" (valueChange)="due.set($event)" /></hydra-field>
            }
          </section>
          <hydra-field [label]="'Quantité couverte' + (unit() ? ' (' + unit() + ')' : '')" for="st-qty" [optional]="true" help="La longueur ou le volume que cet essai prouve. Vide : tout l'article."><input #q id="st-qty" class="hy-input num" inputmode="decimal" [value]="quantity()" (input)="quantity.set(q.value)" /></hydra-field>
          <hydra-field label="Lieu" for="st-place" [optional]="true"><input #p id="st-place" class="hy-input" maxlength="120" placeholder="Ex. : du regard 4 au regard 7" [value]="place()" (input)="place.set(p.value)" /></hydra-field>
          <hydra-field label="Présent pour le client ou le laboratoire" for="st-by" [optional]="true"><input #b id="st-by" class="hy-input" maxlength="80" list="st-witnesses" autocomplete="off" [value]="witness()" (input)="witness.set(b.value)" /></hydra-field>
          <datalist id="st-witnesses">@for (w of s.witnesses; track w) { <option [value]="w"></option> }</datalist>
          <hydra-field label="N° du PV" for="st-ref" [optional]="true"><input #r id="st-ref" class="hy-input" maxlength="80" [value]="reference()" (input)="reference.set(r.value)" /></hydra-field>
          <hydra-field label="Note" for="st-note" [optional]="sure() !== 'outside'"><input #n id="st-note" class="hy-input" maxlength="500" [value]="note()" (input)="note.set(n.value)" /></hydra-field>
          }
        } @else if (failed()) { <p class="bad" role="alert"><hydra-icon name="late" /> Impossible de lire ce chantier. <hydra-button kind="quiet" icon="redo" label="Réessayer" (press)="load()" /></p> }
        @if (problem()) { <p #alert class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
      </div>
      @if (start()?.articles?.length) {
        <div foot class="acts">
          <hydra-button [kind]="sure() ? 'plain' : 'main'" icon="ok" label="Enregistrer" [busy]="busy()" (press)="save('')" />
          @if (sure() === 'twin') { <hydra-button kind="main" icon="approve" label="C'est un autre essai" [busy]="busy()" (press)="save('twin')" /> }
          @if (sure() === 'outside') { <hydra-button kind="main" icon="approve" label="Il est conforme, la note dit pourquoi" [busy]="busy()" (press)="save('outside')" /> }
        </div>
      }
    </hydra-panel>
  `,
  styles: `
    .form, section { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .form { gap: var(--hy-4); }
    h3, p { margin: 0; }
    h3 { font-size: var(--hy-text); }
    small { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 500; }
    select { width: 100%; min-width: 0; text-overflow: ellipsis; }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); align-items: start; }
    .num { text-align: end; }
    .pick, .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .pick label { display: inline-flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); padding: 0 var(--hy-3); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface);
      font-weight: 600; cursor: pointer; }
    .pick label:focus-within { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .pick input { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    .file { display: flex; align-items: center; justify-content: space-between; gap: var(--hy-2); }
    .file span { min-width: 0; overflow-wrap: anywhere; }
    .bad { display: flex; gap: var(--hy-2); align-items: flex-start; color: var(--hy-bad); font-weight: 600; }
  `,
})
export class SiteTestFormComponent {
  readonly saved = output<SiteTest>();
  private readonly api = inject(SiteTestApi);
  private readonly gone = inject(DestroyRef);
  private readonly injector = inject(Injector);
  private readonly alert = viewChild<ElementRef<HTMLElement>>('alert');
  private request: Subscription | null = null;
  private id = '';
  private again = false;

  protected readonly results: ChoiceOption[] = [{ value: 'yes', label: 'Conforme', icon: 'ok' }, { value: 'no', label: 'Non conforme', icon: 'refused' }, { value: 'wait', label: 'Laboratoire', icon: 'waiting' }];
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly old = signal<SiteTest | null>(null);
  protected readonly sites = signal<TestChoice[]>([]);
  protected readonly needPhoto = signal(true);
  protected readonly site = signal('');
  protected readonly day = signal('');
  protected readonly start = signal<TestStart | null>(null);
  protected readonly failed = signal(false);
  protected readonly article = signal('');
  protected readonly kind = signal('');
  protected readonly values = signal<Record<string, string>>({});
  protected readonly result = signal('');
  protected readonly due = signal('');
  protected readonly quantity = signal('');
  protected readonly place = signal('');
  protected readonly witness = signal('');
  protected readonly reference = signal('');
  protected readonly note = signal('');
  protected readonly files = signal<File[]>([]);
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  protected readonly sure = signal<Sure>('');
  private readonly chosen = computed(() => this.start()?.articles.find(a => a.id === this.article()));
  private readonly picked = computed(() => this.start()?.kinds.find(k => k.id === this.kind()));
  /** The server keeps 20 files at most for one test. */
  protected readonly canAdd = computed(() => (this.old()?.files.length ?? 0) + MAX_FILES <= 20);
  protected readonly unit = computed(() => this.chosen()?.unit ?? '');
  protected readonly asked = computed(() => this.chosen()?.asked ?? []);
  protected readonly kinds = computed(() => { const asked = this.asked(), all = this.start()?.kinds ?? []; return [...all.filter(k => asked.includes(k.id)), ...all.filter(k => !asked.includes(k.id))]; });
  protected readonly measures = computed(() => this.picked()?.measures ?? []);
  protected readonly expected = computed(() => this.day() ? addDays(this.day(), this.picked()?.resultDays ?? 0) : '');

  /** site and day: known when the form is opened from the sheet of a day. */
  show(sites: TestChoice[], needPhoto: boolean, site = '', day = ''): void {
    let last = '';
    try { last = localStorage.getItem(LAST_SITE) ?? ''; } catch { /* only a comfort */ }
    this.sites.set(sites);
    this.needPhoto.set(needPhoto);
    this.fill(null);
    this.site.set([site, last].find(id => sites.some(s => s.id === id)) ?? (sites.length === 1 ? sites[0].id : ''));
    if (day) this.day.set(day);
    this.load();
  }

  edit(t: SiteTest): void { this.fill(t); this.site.set(t.projectId); this.load(); }

  private fill(t: SiteTest | null): void {
    this.id = t?.id ?? crypto.randomUUID();
    this.again = false;
    this.old.set(t);
    this.day.set(t?.day ?? todayInTunis());
    this.article.set(t?.articleId ?? '');
    this.kind.set(t?.testId ?? '');
    this.values.set(Object.fromEntries((t?.values ?? []).map(v => [v.measureId, qty(v.value)])));
    this.result.set(!t || t.conform === null ? '' : t.conform ? 'yes' : 'no');
    this.due.set(t?.due ?? '');
    this.quantity.set(t?.quantity == null ? '' : qty(t.quantity));
    this.place.set(t?.place ?? '');
    this.witness.set(t?.witness ?? '');
    this.reference.set(t?.reference ?? '');
    this.note.set(t?.note ?? '');
    this.files.set([]);
    this.problem.set('');
    this.sure.set('');
    this.dirty.set(false);
    this.open.set(true);
  }

  protected load(): void {
    this.request?.unsubscribe();
    this.start.set(null);
    this.failed.set(false);
    if (!this.site()) return;
    this.request = this.api.start(this.site()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: s => {
        if (!s.articles.some(a => a.id === this.article())) this.article.set('');
        if (!s.kinds.some(k => k.id === this.kind())) this.kind.set('');
        this.start.set(s);
      },
      error: () => this.failed.set(true),
    });
  }

  /** One test asked by the article: it is the one. */
  protected pickArticle(id: string): void {
    this.article.set(id);
    if (!this.kind() && this.asked().length === 1) this.kind.set(this.asked()[0]);
    this.dirty.set(true);
  }

  protected limit(m: TestMeasure): string { return limitText(m); }
  protected outside(m: TestMeasure): boolean { return isOutside(m, num(this.values()[m.id!] ?? '')); }
  protected put(id: string, v: string): void { this.values.update(all => ({ ...all, [id]: v })); }

  protected async pick(e: Event): Promise<void> {
    const box = e.target as HTMLInputElement, chosen = Array.from(box.files ?? []).slice(0, MAX_FILES - this.files().length);
    box.value = '';
    const ready = await Promise.all(chosen.map(f => f.type.startsWith('image/') ? compressImage(f).catch(() => f) : f));
    this.files.update(all => [...all, ...ready].slice(0, MAX_FILES));
    this.dirty.set(true);
  }
  protected dropFile(i: number): void { this.files.update(all => all.filter((_, x) => x !== i)); }

  /** The sentence that says what is missing, or ''. */
  private missing(): string {
    const n = this.quantity().trim() ? num(this.quantity()) : 1;
    if (!this.day()) return 'Dites le jour de l\'essai.';
    if (this.day() > todayInTunis()) return 'Le jour de l\'essai est dans le futur.';
    if (!this.old() && this.needPhoto() && !this.files().length) return 'Ajoutez une photo : l\'appareil de mesure, l\'échantillon ou le PV signé.';
    if (!this.article()) return 'Choisissez l\'article.';
    if (!this.kind()) return 'Choisissez l\'essai.';
    const wrong = this.measures().find(m => { const t = (this.values()[m.id!] ?? '').trim(), v = num(t); return t && (v === null || Number.isNaN(v)); });
    if (wrong) return `« ${wrong.label} » : écrivez un nombre.`;
    if (!this.result()) return 'Dites le résultat. S\'il vient plus tard, choisissez « Laboratoire ».';
    if (n === null || Number.isNaN(n) || n <= 0) return 'La quantité couverte est un nombre plus grand que zéro.';
    return '';
  }

  /** On a phone the sentence is under the fold: it is brought into view. */
  private say(problem: string): void {
    this.problem.set(problem);
    if (problem) afterNextRender(() => this.alert()?.nativeElement.scrollIntoView({ block: 'nearest' }), { injector: this.injector });
  }

  protected save(sure: Sure): void {
    const problem = this.missing() || (sure === 'outside' && !this.note().trim() ? 'Écrivez dans la note pourquoi cet essai est conforme.' : ''), text = (s: string) => s.trim() || null;
    if (!problem) this.sure.set('');
    this.say(problem);
    if (problem || this.busy()) return;
    if (sure === 'twin') this.again = true;
    const body: NewSiteTest = {
      id: this.id, projectId: this.site(), articleId: this.article(), testId: this.kind(), day: this.day(), place: text(this.place()), quantity: this.quantity().trim() ? num(this.quantity()) : null,
      conform: this.result() === 'wait' ? null : this.result() === 'yes', dueOn: this.result() === 'wait' ? this.due() || null : null, reference: text(this.reference()), witness: text(this.witness()), note: text(this.note()),
      values: this.measures().filter(m => this.values()[m.id!]?.trim()).map(m => ({ measureId: m.id!, value: num(this.values()[m.id!])! })), sameAgain: this.again, sureConform: sure === 'outside', version: this.old()?.version ?? 0,
    };
    this.busy.set(true);
    // The photos first: if the network fails after them, the form stays open and only the rest is sent again.
    const changed = defer(() => { const f = this.files(); return f.length ? concat(...f.map(x => this.api.addFile(this.id, x).pipe(tap(() => this.files.update(all => all.filter(y => y !== x)))))).pipe(last(), switchMap(() => this.api.change(body))) : this.api.change(body); });
    (this.old() ? changed : this.api.create(body, this.files())).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: t => {
        try { localStorage.setItem(LAST_SITE, this.site()); } catch { /* only a comfort */ }
        this.busy.set(false);
        this.dirty.set(false);
        this.open.set(false);
        this.saved.emit(t);
      },
      error: err => {
        const code = err?.error?.code;
        this.busy.set(false);
        this.sure.set(code === 'SITE_TEST_TWIN' ? 'twin' : code === 'SITE_TEST_OUTSIDE' ? 'outside' : '');
        this.say(serverMessage(err, 'L\'essai n\'est pas enregistré. Réessayez : il ne sera pas compté deux fois.'));
      },
    });
  }
}
