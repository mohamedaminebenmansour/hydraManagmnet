import { Injectable, computed, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Router } from '@angular/router';
import { Observable, Subject, catchError, defer, map, of, switchMap, take, tap } from 'rxjs';
import { silence } from './push-start';

export interface Me {
  // NOTE (optional backend gap): /api/auth/me currently returns no id, so
  // isAssignee() in tickets won't match until the backend includes it.
  id?: string;
  email: string;
  fullName: string;
  isOwner: boolean;
  mustChangePassword?: boolean;
  phone?: string | null;
  jobTitle?: string | null;
  lastLoginAt?: string | null;
  passwordChangedAt?: string | null;
  permissions: string[];
  /** T121: the company asks for the sign-in in two steps and this person has not set it up. */
  mustSetSecondStep?: boolean;
  /** T68: « Ma caisse » is in the menu of this person only. */
  holdsCashBox?: boolean;
  /** T201: this is the support, reading until this hour. */
  support?: { until: string; role: string } | null;
  /** T205: only when there is something to say. The days are for the gérant; the others learn that nothing is saved any more. */
  plan?: Plan | null;
}

export interface Plan { state: 'ENDING' | 'GRACE' | 'READ_ONLY'; trial?: boolean | null; last?: string | null; readOnlyFrom?: string | null; contact?: string | null }

/** T121: the password is good, the code of the phone is awaited. deviceDays 0: this device cannot be known. */
export interface CodeNeeded { secondStep: true; deviceDays: number }
export const codeNeeded = (r: Me | CodeNeeded): r is CodeNeeded => 'secondStep' in r;

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly meSignal = signal<Me | null>(null);
  readonly me = this.meSignal.asReadonly();
  // Backend sends 'PERM_TICKET_READ' (Spring authority format); we normalize once, here:
  readonly permissions = computed(() =>
    new Set((this.meSignal()?.permissions ?? []).map(p => p.replace('PERM_', ''))));

  /** T182: the sign-in ended while somebody was working. The page stays, with what was typed; the window of `AppComponent` asks for the password over it. */
  readonly ended = signal(false);
  private readonly back$ = new Subject<boolean>();

  constructor(private http: HttpClient, private router: Router) {}

  /** true once the same person has signed in again: what the server refused is then sent again. false: not now. */
  signedBack(): Observable<boolean> { return defer(() => { this.ended.set(true); return this.back$.pipe(take(1)); }); }

  /** The cookie of the sign-in changes with it: one reading brings the new one before anything is sent again. */
  goOn(): void { this.check().subscribe(ok => { if (ok) { this.ended.set(false); this.back$.next(true); } }); }

  /** Closed without signing in: the page stays as it is, and the next press asks again. */
  later(): void { this.ended.set(false); this.back$.next(false); }

  leave(): void { this.meSignal.set(null); this.ended.set(false); this.back$.next(false); this.router.navigate(['/login']); }

  can(perm: string): boolean {
    return !perm || this.permissions().has(perm);
  }

  check(): Observable<boolean> {
    return this.http.get<Me>('/api/auth/me').pipe(
      tap(me => this.meSignal.set(me)),
      map(() => true),
      catchError(() => of(false))
    );
  }

  login(email: string, password: string): Observable<Me | CodeNeeded> {
    const send = () => this.http.post<Me | CodeNeeded>('/api/auth/login', { email, password })
      .pipe(tap(r => { if (!codeNeeded(r)) this.meSignal.set(r); }));
    // /login opened directly (bookmark): no request was made yet, so the XSRF cookie is missing and the POST gets a 403.
    return document.cookie.includes('XSRF-TOKEN=') ? send() : this.check().pipe(switchMap(send));
  }

  /** T201: the support, with the code of the gérant. The cookie must be there before; « me » would answer 401 and open « Se connecter ». */
  supportSignIn(code: string, name: string): Observable<Me> {
    const send = () => this.http.post<Me>('/api/support/sign-in', { code, name }).pipe(tap(me => this.meSignal.set(me)));
    return document.cookie.includes('XSRF-TOKEN=') ? send() : this.http.get('/api/auth/mail-status').pipe(switchMap(send));
  }

  /** The second step: the code of the phone, or one of the paper. */
  sendCode(code: string, remember: boolean): Observable<Me> {
    return this.http.post<Me>('/api/auth/login/code', { code, remember }).pipe(tap(me => this.meSignal.set(me)));
  }

  logout(): void {
    const support = !!this.meSignal()?.support;
    void silence();                                  // T184: signed out, this device is told nothing more
    this.http.post('/api/auth/logout', {}).subscribe({
      complete: () => { this.meSignal.set(null); this.router.navigate([support ? '/support' : '/login']); }
    });
  }
}