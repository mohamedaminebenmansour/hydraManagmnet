import { TestBed } from '@angular/core/testing';
import { FileInputComponent } from './file-input.component';
import { MoneyInputComponent } from './money-input.component';
import { PickComponent, PickOption } from './pick.component';
import { leaveGuard } from './leave.guard';
import { readMoney } from './money-text';
import { DateInputComponent } from './date-input.component';
import { dateText, readDate } from './date-text';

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
