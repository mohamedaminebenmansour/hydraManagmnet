import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T411 (docs/modules/organization/modules.md). Mirrors tn.hydra.modules.Modules.Line. `waits`: the lines of « À faire » of the company in this part. */
export interface ModuleLine { code: string; label: string; holds: string; loses: string; enabled: boolean; waits: number; changedBy: string | null; changedAt: string | null }

@Injectable({ providedIn: 'root' })
export class ModulesApi {
  private readonly http = inject(HttpClient);
  lines(): Observable<ModuleLine[]> { return this.http.get<ModuleLine[]>('/api/modules'); }
  turn(code: string, enabled: boolean): Observable<ModuleLine[]> { return this.http.put<ModuleLine[]>(`/api/modules/${code}`, { enabled }); }
}
