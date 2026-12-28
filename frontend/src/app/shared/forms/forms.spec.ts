import { TestBed } from '@angular/core/testing';
import { FileInputComponent } from './file-input.component';
import { MoneyInputComponent } from './money-input.component';
import { PickComponent, PickOption } from './pick.component';
import { leaveGuard } from './leave.guard';
import { readMoney } from './money-text';
import { DateInputComponent } from './date-input.component';
import { dateText, quickDates, readDate, tooFarAhead } from './date-text';

describe('shared/forms', () => {
  it('reads a date day first, whatever the browser language, and refuses a date that does not exist', () => {
    for (const t of ['20/12/2026', '20122026', '20-12-26', '20.12.2026', ' 20 12 2026 ']) expect(readDate(t)).withContext(t).toBe('2026-12-20');
    expect(readDate('2/1/27')).toBe('2027-01-02');
    expect(readDate('')).toBe('');
    for (const t of ['31/02/2026', '12/20/2026', 'demain', '2026']) expect(readDate(t)).withContext(t).toBeUndefined();
    expect(dateText('2026-12-20')).toBe('20/12/2026');
  });

  it('date: shows jj/mm/aaaa, gives ISO to the page, and empties the value while the text is wrong', () => {
    const f = TestBed.createComponent(DateInputComponent);
    f.componentRef.setInput('inputId', 'd');
    f.componentRef.setInput('value', '2026-12-20');
    f.detectChanges();
    const box = f.nativeElement.querySelector('input') as HTMLInputElement;
    expect(box.value).toBe('20/12/2026');
    box.value = '01012027'; box.dispatchEvent(new Event('input')); f.detectChanges();
    expect(f.componentInstance.value()).toBe('2027-01-01');
    box.dispatchEvent(new Event('blur')); f.detectChanges();
    expect(box.value).toBe('01/01/2027');
    box.value = '32/01/2027'; box.dispatchEvent(new Event('input')); f.detectChanges();
    expect(f.componentInstance.value()).toBe('');
    expect(box.getAttribute('aria-invalid')).toBe('true');
  });

  it('date: tells the page about a text that is not a date, once it is left, and when it is good again (T305)', () => {
    const f = TestBed.createComponent(DateInputComponent);
    f.componentRef.setInput('inputId', 'd');
    f.detectChanges();
    const said: boolean[] = [];
    f.componentInstance.unreadable.subscribe(w => said.push(w));
    const box = f.nativeElement.querySelector('input') as HTMLInputElement;
    const type = (text: string) => { box.value = text; box.dispatchEvent(new Event('input')); };
    type('31'); type('31/02'); type('31/02/27');
    expect(said).withContext('not in the middle of the typing').toEqual([]);
    box.dispatchEvent(new Event('blur')); box.dispatchEvent(new Event('blur'));
    expect(said).toEqual([true]);
    type('28/02/27');
    expect(said).toEqual([true, false]);
    expect(f.componentInstance.value()).toBe('2027-02-28');
  });

  it('date: the usual dates in one press, on the calendar of the person (T138)', () => {
    const late = new Date(2027, 0, 31, 0, 20);
    expect(quickDates('past', late).map(q => q.value)).toEqual(['2027-01-31', '2027-01-30']);
    expect(quickDates('due', new Date(2028, 1, 1)).map(q => q.value)).toEqual(['2028-02-01', '2028-02-29']);
    expect(quickDates('due', new Date(2026, 11, 5))[1].value).toBe('2026-12-31');
    // T297: the next year typed by mistake is seen, a post-dated cheque is not.
    expect(tooFarAhead('2027-12-05', new Date(2026, 11, 5))).toContain("vérifiez l'année");
    expect(tooFarAhead('2027-06-05', new Date(2026, 11, 5))).toBe('');
    expect(tooFarAhead('')).toBe('');
    const f = TestBed.createComponent(DateInputComponent);
    f.componentRef.setInput('inputId', 'd');
    f.detectChanges();
    expect(f.nativeElement.querySelectorAll('button').length).withContext('only where a page asks for it').toBe(0);
    f.componentRef.setInput('quick', 'past');
    f.detectChanges();
    const yesterday = f.nativeElement.querySelectorAll('button')[1] as HTMLButtonElement;
    expect(yesterday.textContent).toBe('Hier');
    yesterday.click(); f.detectChanges();
    expect(f.componentInstance.value()).toBe(quickDates('past')[1].value);
    expect(f.nativeElement.querySelector('input').value).toBe(dateText(quickDates('past')[1].value));
    expect(yesterday.getAttribute('aria-pressed')).toBe('true');
  });

  it('list: the last choice comes first, and only when it helps (T138)', () => {
    localStorage.removeItem('hydra-last-essai');
    const list: PickOption[] = [{ id: '1', label: 'PRJ-A' }, { id: '2', label: 'PRJ-B' }, { id: '3', label: 'PRJ-C', detail: 'Nord' }];
    const make = (options: PickOption[]) => {
      const f = TestBed.createComponent(PickComponent);
      f.componentRef.setInput('inputId', 'p'); f.componentRef.setInput('options', options); f.componentRef.setInput('remember', 'essai');
      f.detectChanges();
      const box = f.nativeElement.querySelector('input') as HTMLInputElement;
      box.click(); f.detectChanges();
      return { f, box, lines: () => Array.from<HTMLElement>(f.nativeElement.querySelectorAll('.opt')).map(o => o.textContent!.trim()) };
    };
    const a = make(list);
    expect(a.lines()).toEqual(['PRJ-A', 'PRJ-B', 'PRJ-CNord']);
    a.f.nativeElement.querySelectorAll('.opt')[2].click();
    const b = make(list);
    expect(b.lines()).toEqual(['PRJ-CDernier choix · Nord', 'PRJ-A', 'PRJ-B']);
    b.box.value = 'prj'; b.box.dispatchEvent(new Event('input')); b.f.detectChanges();
    expect(b.lines()[0]).withContext('a search keeps its own order').toBe('PRJ-A');
    expect(make(list.slice(0, 2)).lines()).withContext('no longer in the list').toEqual(['PRJ-A', 'PRJ-B']);
    localStorage.removeItem('hydra-last-essai');
  });

  it('reads every way of writing an amount, and never rounds in silence', () => {
    for (const t of ['1250,5', '1 250,500', '1\u202f250,5', '1.250,5', '1250.5', '1,250.5', ' 1250,5 TND ']) expect(readMoney(t)).withContext(t).toBe(1250.5);
    expect(readMoney('')).toBeNull();
    for (const t of ['12,3456', 'douze', '-5', '1,2,3']) expect(readMoney(t)).withContext(t).toBeUndefined();
  });

  it('amount: keeps the typed text, then writes it in full, and follows the page', () => {
    const f = TestBed.createComponent(MoneyInputComponent);
    f.componentRef.setInput('inputId', 'a');
    let bad = false;
    f.componentInstance.unreadable.subscribe(b => bad = b);
    f.detectChanges();
    const box = f.nativeElement.querySelector('input') as HTMLInputElement;
    const type = (t: string) => { box.value = t; box.dispatchEvent(new Event('input')); f.detectChanges(); };
    type('1250,5');
    expect(box.value).toBe('1250,5');
    expect(f.componentInstance.value()).toBe(1250.5);
    box.dispatchEvent(new Event('blur')); f.detectChanges();
    expect(box.value).toBe('1\u00a0250,500');
    type('12,3456');
    expect(bad).toBeTrue();
    expect(f.componentInstance.value()).toBeNull();
    expect(box.value).withContext('the text stays, to be corrected').toBe('12,3456');
    f.componentRef.setInput('value', 80); f.detectChanges();
    expect(box.value).toBe('80,000');
  });

  it('list: accents ignored, keyboard only, Échap closes the list and not the panel', () => {
    const f = TestBed.createComponent(PickComponent);
    f.componentRef.setInput('inputId', 'p');
    f.componentRef.setInput('options', [{ id: '1', label: 'Réservoir' }, { id: '2', label: 'Siège' }]);
    let picked: PickOption | null | undefined;
    f.componentInstance.picked.subscribe(o => picked = o);
    f.detectChanges();
    const box = f.nativeElement.querySelector('input') as HTMLInputElement;
    const key = (k: string) => { const e = new KeyboardEvent('keydown', { key: k, bubbles: true, cancelable: true }); box.dispatchEvent(e); f.detectChanges(); return e; };
    let seenOutside = 0;
    f.nativeElement.addEventListener('keydown', () => seenOutside++);
    key('ArrowDown');
    expect(box.getAttribute('aria-expanded')).toBe('true');
    key('Escape');
    expect(box.getAttribute('aria-expanded')).toBe('false');
    expect(seenOutside).withContext('only the arrow went further').toBe(1);
    box.value = 'siege'; box.dispatchEvent(new Event('input')); f.detectChanges();
    expect(f.nativeElement.querySelectorAll('[role=option]').length).toBe(1);
    key('Enter');
    expect(picked!.id).toBe('2');
  });

  it('file: refuses what the server refuses', async () => {
    const f = TestBed.createComponent(FileInputComponent);
    f.componentRef.setInput('inputId', 'f');
    f.detectChanges();
    const drop = async (name: string) => {
      const data = new DataTransfer(); data.items.add(new File(['x'], name));
      f.nativeElement.querySelector('label').dispatchEvent(new DragEvent('drop', { dataTransfer: data, cancelable: true }));
      await f.whenStable(); f.detectChanges();
    };
    await drop('x.exe');
    expect(f.componentInstance.file()).toBeNull();
    expect(f.nativeElement.textContent).toContain('PDF ou une image');
    await drop('facture.pdf');
    expect(f.componentInstance.file()!.name).toBe('facture.pdf');
  });

  it('leaving asks only when something was typed', () => {
    const ask = spyOn(window, 'confirm').and.returnValue(false);
    const leave = (dirty: boolean) => leaveGuard({ dirty: () => dirty }, null!, null!, null!);
    expect(leave(false)).toBeTrue();
    expect(ask).not.toHaveBeenCalled();
    expect(leave(true)).toBeFalse();
  });
});
