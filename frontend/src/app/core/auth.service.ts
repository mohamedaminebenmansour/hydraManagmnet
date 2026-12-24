import { Injectable, computed, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Router } from '@angular/router';
import { Observable, catchError, map, of, switchMap, tap } from 'rxjs';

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
}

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

  constructor(private http: HttpClient, private router: Router) {}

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

  /** The second step: the code of the phone, or one of the paper. */
  sendCode(code: string, remember: boolean): Observable<Me> {
    return this.http.post<Me>('/api/auth/login/code', { code, remember }).pipe(tap(me => this.meSignal.set(me)));
  }

  logout(): void {
    this.http.post('/api/auth/logout', {}).subscribe({
      complete: () => { this.meSignal.set(null); this.router.navigate(['/login']); }
    });
  }
}