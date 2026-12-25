import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { IconName } from '@app/shared/ui/icons';

/** T165 (docs/modules/subcontract/qui-apporte-quoi.md): mirrors SupplyTermController. */
export type SupplyKind = 'MATERIAL' | 'MACHINE' | 'DRIVER' | 'FUEL' | 'LODGING' | 'OTHER';
export type SupplyWho = 'HE' | 'FREE' | 'DEDUCT' | 'ASK';
export interface SupplyTerm { kind: SupplyKind; itemId: string | null; itemName: string | null; who: SupplyWho; price: number | null; unit: string | null }
export interface SupplyModel { code: string; label: string; hint: string; who: Partial<Record<SupplyKind, SupplyWho>> }
/** from: whose table counts, null when nobody wrote one. own: written at this place. onPaper: signed without a table, it may be copied once from the paper. */
export interface SupplyPage {
  from: 'CONTRACT' | 'SITE' | 'COMPANY' | null; own: boolean; terms: SupplyTerm[]; canEdit: boolean; frozen: boolean; onPaper: boolean; canSite: boolean; canCompany: boolean; rev: string;
  models: SupplyModel[]; items: { id: string; name: string; unit: string }[];
}
export type SupplyPlace = { contractId: string } | { projectId: string } | Record<string, never>;

export const SUPPLY_KINDS: { kind: SupplyKind; label: string; icon: IconName; per: string }[] = [
  { kind: 'MATERIAL', label: 'Matériel', icon: 'stock', per: '' }, { kind: 'MACHINE', label: 'Engin', icon: 'delivery', per: 'heure' }, { kind: 'DRIVER', label: 'Chauffeur', icon: 'person', per: 'heure' },
  { kind: 'FUEL', label: 'Carburant', icon: 'fuel', per: 'L' }, { kind: 'LODGING', label: 'Logement', icon: 'home', per: 'jour' }, { kind: 'OTHER', label: 'Autre', icon: 'none', per: '' },
];
export const SUPPLY_WHO: { value: SupplyWho; label: string }[] = [
  { value: 'ASK', label: 'À décider' }, { value: 'HE', label: 'Il l\'apporte' }, { value: 'FREE', label: 'Nous le donnons' }, { value: 'DEDUCT', label: 'Donné et déduit' },
];
export const SUPPLY_FROM: Record<'CONTRACT' | 'SITE' | 'COMPANY', string> = { CONTRACT: 'écrit pour ce contrat', SITE: 'la règle du chantier', COMPANY: 'la règle de l\'entreprise' };

@Injectable({ providedIn: 'root' })
export class SupplyApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/subcontracts/supply';

  read(place: SupplyPlace): Observable<SupplyPage> { return this.http.get<SupplyPage>(this.base, { params: place }); }
  save(place: SupplyPlace, terms: SupplyTerm[], rev: string): Observable<void> { return this.http.put<void>(this.base, { terms, rev }, { params: new HttpParams({ fromObject: place }) }); }
}
