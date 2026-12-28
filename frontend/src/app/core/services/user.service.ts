import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, map, catchError, of } from 'rxjs';
import { seen } from '@app/core/edition';
import { ROLE_OPTIONS, roleVisual } from '@app/shared/hydra-design';
import { HeldItem, WorkLeft, UserCreate, UserDto, UserOptionDto, UserUpdate, RoleAssign, UserActivity, UserSummary } from '@app/core/models/user.model';

export interface RoleOption { code: string; label: string; icon: string; color: string; soft: string }

@Injectable({ providedIn: 'root' })
export class UserService {
  private http = inject(HttpClient);

  /** GET /api/users (admin). */
  list(): Observable<UserDto[]> {
    return this.http.get<UserDto[]>('/api/users');
  }

  /** GET /api/users/export: the Excel of the list, with the filters of the page. */
  excel(params: Record<string, string>): Observable<Blob> {
    return this.http.get('/api/users/export', { params, responseType: 'blob' });
  }

  /** GET /api/users/options — lightweight list for pickers. */
  options(): Observable<UserOptionDto[]> {
    return this.http.get<UserOptionDto[]>('/api/users/options');
  }

  /** Every role a person can be given, the ones of the company too; the list written in the screens forgot the storekeeper and the chef d'équipe (T157). */
  roleOptions(): Observable<RoleOption[]> {
    return this.http.get<{ code: string; label: string }[]>('/api/roles').pipe(
      map(all => all.map(r => ({ ...roleVisual(r.code), code: r.code, label: r.label }))), catchError(() => of(ROLE_OPTIONS)));
  }

  /** GET /api/users/summary */
  summary(): Observable<UserSummary> {
    return this.http.get<UserSummary>('/api/users/summary');
  }

  /** GET /api/users/{id}/activity?limit=20 */
  activity(id: string, limit = 20): Observable<UserActivity[]> {
    return this.http.get<UserActivity[]>(`/api/users/${id}/activity`, { params: { limit } });
  }

  /** POST /api/users */
  create(body: UserCreate): Observable<UserDto> {
    return this.http.post<UserDto>('/api/users', body);
  }

  /** One account, as it is now (the list may be old). */
  get(id: string): Observable<UserDto> { return this.http.get<UserDto>(`/api/users/${id}`); }

  /** PUT /api/users/{id} */
  update(id: string, body: UserUpdate, edition?: string | null): Observable<UserDto> {
    return this.http.put<UserDto>(`/api/users/${id}`, body, seen(edition));
  }

  /** PUT /api/users/{id}/roles */
  assignRoles(id: string, body: RoleAssign, edition?: string | null): Observable<UserDto> {
    return this.http.put<UserDto>(`/api/users/${id}/roles`, body, seen(edition));
  }

  /** POST /api/users/{id}/activate */
  activate(id: string): Observable<void> { return this.http.post<void>(`/api/users/${id}/activate`, {}); }

  /** T37 A11: the company money this person still holds. */
  held(id: string): Observable<HeldItem[]> { return this.http.get<HeldItem[]>(`/api/users/${id}/held`); }

  /** T336: the tickets and the approvals that wait for this person, and giving them to somebody. */
  workLeft(id: string): Observable<WorkLeft> { return this.http.get<WorkLeft>(`/api/work-left/${id}`); }
  giveWork(id: string, toUserId: string): Observable<WorkLeft> { return this.http.post<WorkLeft>(`/api/work-left/${id}/give`, { toUserId }); }

  /** cutNow: the access is closed before the money is handed over. */
  deactivate(id: string, cutNow: boolean): Observable<void> { return this.http.post<void>(`/api/users/${id}/deactivate`, { cutNow }); }

  /** POST /api/users/{id}/reset-password — returns {temporaryPassword} when blank. */
  resetPassword(id: string, newPassword?: string): Observable<{ temporaryPassword?: string }> {
    return this.http.post<{ temporaryPassword?: string }>(`/api/users/${id}/reset-password`, { newPassword: newPassword ?? null });
  }

  /** POST /api/users/{id}/send-reset-link */
  sendResetLink(id: string): Observable<void> {
    return this.http.post<void>(`/api/users/${id}/send-reset-link`, {});
  }

  /** POST /api/users/{id}/resend-invitation */
  resendInvitation(id: string): Observable<void> {
    return this.http.post<void>(`/api/users/${id}/resend-invitation`, {});
  }

  /** PUT /api/users/{id}/absence — set or clear absence (null = end). */
  setAbsence(id: string, absentUntil: string | null): Observable<{ ok: boolean; error?: string }> {
    return this.http.put(`/api/users/${id}/absence`, { absentUntil }).pipe(
      map(() => ({ ok: true })),
      catchError(err => of({ ok: false, error: err?.error?.message ?? 'Erreur' }))
    );
  }
}
