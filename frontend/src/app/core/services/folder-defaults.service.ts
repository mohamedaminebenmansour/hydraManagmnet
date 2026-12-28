import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

/** docs/modules/document/acces-dossiers.md: mirrors tn.hydra.security.FolderDefaults. Who opens which folder, for the whole company. */
export interface FolderRights { roleCode: string; canRead: boolean; canUpload: boolean; canDownload: boolean; canApprove: boolean; canDelete: boolean }

export interface FolderDefault {
  code: string; name: string; parentCode: string | null; source: 'STANDARD' | 'COMPANY' | 'PARENT'; holdsPrices: boolean; byHand: number; rights: FolderRights[];
  /** Who opens it besides those of its main folder (T303). */
  also: FolderRights[];
}

export interface FolderRole { code: string; label: string; seesPrices: boolean }

/** What the new values of HYDRA open, for a company that was there before them. */
export interface FolderOffer { folder: string; role: string; canUpload: boolean }

export interface FolderDefaultsPage { folders: FolderDefault[]; roles: FolderRole[]; chantiers: number; offer: FolderOffer[]; mayAccept: boolean }

@Injectable({ providedIn: 'root' })
export class FolderDefaultsService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/folder-defaults';

  page(): Observable<FolderDefaultsPage> { return this.http.get<FolderDefaultsPage>(this.base); }
  change(code: string, rights: FolderRights[]): Observable<FolderDefaultsPage> { return this.http.put<FolderDefaultsPage>(`${this.base}/${code}`, { rights }); }
  answer(yes: boolean): Observable<FolderDefaultsPage> { return this.http.post<FolderDefaultsPage>(`${this.base}/edition`, { yes }); }
  reset(code: string): Observable<FolderDefaultsPage> { return this.http.delete<FolderDefaultsPage>(`${this.base}/${code}`); }
}
