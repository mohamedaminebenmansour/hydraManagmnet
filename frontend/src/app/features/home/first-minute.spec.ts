import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { AuthService } from '@app/core/auth.service';
import { First, FirstMinuteComponent, firstWords } from './first-minute.component';

describe('The first minute (T375)', () => {
  const show = (first: First | null) => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting(), { provide: AuthService, useValue: { me: () => ({ id: 'spec' }) } }] });
    const f = TestBed.createComponent(FirstMinuteComponent);
    f.detectChanges();
    TestBed.inject(HttpTestingController).expectOne('/api/home/first').flush(first);
    f.detectChanges();
    return f.nativeElement as HTMLElement;
  };
  const day: First = { kind: 'EVENING', entryId: null, by: null, site: null, sites: 3 };
  beforeEach(() => localStorage.removeItem('hydra.first.spec'));
  afterEach(() => localStorage.removeItem('hydra.first.spec'));

  it('one sentence, one button, one real photo', () => {
    const e = show({ kind: 'CHECK', entryId: 'e1', by: 'MO-A', site: 'PRJ-B', sites: 0 });
    expect(e.querySelectorAll('a, button').length).toBe(1);
    expect(e.querySelector('a')!.getAttribute('href')).toBe('/terrain/e1');
    expect(e.textContent).toContain('MO-A a envoyé une photo de PRJ-B');
  });

  it('nothing real to do: nothing is shown', () => {
    const e = show(null);
    expect(e.textContent!.trim()).toBe('');
    expect(e.classList).toContain('none');
  });

  it('the page of the day is proposed until it is opened once', () => {
    show(day).querySelector('a')!.click();
    TestBed.resetTestingModule();
    expect(show(day).textContent!.trim()).toBe('');
  });

  it('says one chantier as one', () => { expect(firstWords({ ...day, sites: 1 }).say).toContain('Votre chantier'); });
});
