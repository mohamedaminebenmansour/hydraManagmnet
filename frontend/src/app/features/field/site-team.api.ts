import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T162 (docs/modules/field/equipe.md): the teams of a chantier, /api/site-teams. A trade and a number, never the name of a worker. */
export interface TeamTrade { name: string; quantity: number }
export interface SiteTeam {
  id: string; name: string; chiefId: string | null; chiefName: string | null; deputyId: string | null; deputyName: string | null; version: number; trades: TeamTrade[];
  /** The last sheet of the day of this team. */
  lastDay: string | null;
}
/** people: who may lead a team here; trades: the words offered. Both empty for who only reads. */
export interface TeamPage { teams: SiteTeam[]; people: { id: string; name: string }[]; trades: string[]; canWrite: boolean }
export interface NewTeam { name: string; chiefId: string | null; deputyId: string | null; trades: TeamTrade[]; version: number | null }

@Injectable({ providedIn: 'root' })
export class SiteTeamApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/site-teams';

  read(projectId: string): Observable<TeamPage> { return this.http.get<TeamPage>(this.base, { params: { projectId } }); }
  save(projectId: string, id: string | null, body: NewTeam): Observable<unknown> {
    return id ? this.http.put(`${this.base}/${id}`, body) : this.http.post(this.base, body, { params: { projectId } });
  }
  archive(id: string, version: number): Observable<unknown> { return this.http.delete(`${this.base}/${id}`, { params: { version } }); }
}
