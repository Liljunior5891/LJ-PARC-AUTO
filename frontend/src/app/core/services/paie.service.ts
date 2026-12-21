import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  AvancePaie, Bulletin, ComptePaie, EmployePaie, EmployePaieRequete, FichePresenceLibre, LigneBulletin, ModePaiementSalaire,
  MoisPaie, ReglagesPaie
} from '../models/paie';

/** Paie et RH : personnel, avances, bulletins du mois, reglages ; et les bulletins de l'employe connecte. */
@Injectable({ providedIn: 'root' })
export class PaieService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/paie`;

  employes(): Observable<EmployePaie[]> {
    return this.http.get<EmployePaie[]>(`${this.base}/employes`);
  }

  creerEmploye(r: EmployePaieRequete): Observable<EmployePaie> {
    return this.http.post<EmployePaie>(`${this.base}/employes`, r);
  }

  modifierEmploye(id: number, r: EmployePaieRequete): Observable<EmployePaie> {
    return this.http.put<EmployePaie>(`${this.base}/employes/${id}`, r);
  }

  fichesPresence(): Observable<FichePresenceLibre[]> {
    return this.http.get<FichePresenceLibre[]>(`${this.base}/employes/fiches-presence`);
  }

  importer(ids: number[]): Observable<EmployePaie[]> {
    return this.http.post<EmployePaie[]>(`${this.base}/employes/importer`, { ids });
  }

  comptes(): Observable<ComptePaie[]> {
    return this.http.get<ComptePaie[]>(`${this.base}/comptes`);
  }

  avances(): Observable<AvancePaie[]> {
    return this.http.get<AvancePaie[]>(`${this.base}/avances`);
  }

  creerAvance(r: { employeId: number; dateAvance: string; montant: number; moisRetenue: string; motif: string }): Observable<AvancePaie> {
    return this.http.post<AvancePaie>(`${this.base}/avances`, r);
  }

  supprimerAvance(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/avances/${id}`);
  }

  mois(mois: string): Observable<MoisPaie> {
    return this.http.get<MoisPaie>(`${this.base}/mois/${mois}`);
  }

  preparer(mois: string): Observable<{ crees: number }> {
    return this.http.post<{ crees: number }>(`${this.base}/mois/${mois}/preparer`, {});
  }

  modifierLignes(id: number, lignes: LigneBulletin[]): Observable<Bulletin> {
    return this.http.put<Bulletin>(`${this.base}/bulletins/${id}/lignes`, { lignes });
  }

  recalculer(id: number): Observable<Bulletin> {
    return this.http.post<Bulletin>(`${this.base}/bulletins/${id}/recalculer`, {});
  }

  rouvrir(id: number): Observable<Bulletin> {
    return this.http.post<Bulletin>(`${this.base}/bulletins/${id}/rouvrir`, {});
  }

  supprimer(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/bulletins/${id}`);
  }

  valider(ids: number[]): Observable<{ nombre: number }> {
    return this.http.post<{ nombre: number }>(`${this.base}/bulletins/valider`, { ids });
  }

  payer(r: { ids: number[]; date: string; mode: ModePaiementSalaire | null; reference: string }): Observable<{ nombre: number }> {
    return this.http.post<{ nombre: number }>(`${this.base}/bulletins/payer`, r);
  }

  reglages(): Observable<ReglagesPaie> {
    return this.http.get<ReglagesPaie>(`${this.base}/reglages`);
  }

  enregistrerReglages(r: ReglagesPaie): Observable<ReglagesPaie> {
    return this.http.put<ReglagesPaie>(`${this.base}/reglages`, r);
  }

  mesBulletins(): Observable<Bulletin[]> {
    return this.http.get<Bulletin[]>(`${this.base}/moi/bulletins`);
  }
}
