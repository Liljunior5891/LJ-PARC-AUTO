import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Page } from '../models/models';
import { CompteAgence, EtatSoldes, LigneRegistre, RequeteCompte, VerificationSolde } from '../models/agences';

/** Les comptes des agences, leurs soldes et leur registre. */
@Injectable({ providedIn: 'root' })
export class SoldesAgencesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/agences`;

  soldes(agenceId?: number | null): Observable<EtatSoldes> {
    let params = new HttpParams();
    if (agenceId) {
      params = params.set('agenceId', agenceId);
    }
    return this.http.get<EtatSoldes>(`${this.base}/soldes`, { params });
  }

  registre(compteId: number, page: number, du?: string, au?: string): Observable<Page<LigneRegistre>> {
    let params = new HttpParams().set('page', page).set('size', 30);
    if (du) {
      params = params.set('du', du);
    }
    if (au) {
      params = params.set('au', au);
    }
    return this.http.get<Page<LigneRegistre>>(`${this.base}/comptes/${compteId}/registre`, { params });
  }

  soldeAu(compteId: number, jour: string): Observable<{ compteId: number; jour: string; solde: number }> {
    return this.http.get<{ compteId: number; jour: string; solde: number }>(`${this.base}/comptes/${compteId}/solde-au`,
      { params: new HttpParams().set('jour', jour) });
  }

  ouvrir(agenceId: number, soldes: { compteId: number; montant: number }[], observation?: string): Observable<EtatSoldes> {
    return this.http.post<EtatSoldes>(`${this.base}/${agenceId}/ouverture`, { soldes, observation });
  }

  verifier(agenceId: number): Observable<VerificationSolde[]> {
    return this.http.post<VerificationSolde[]>(`${this.base}/${agenceId}/verification`, {});
  }

  creerCompte(agenceId: number, r: RequeteCompte): Observable<CompteAgence> {
    return this.http.post<CompteAgence>(`${this.base}/${agenceId}/comptes`, r);
  }

  modifierCompte(id: number, r: RequeteCompte): Observable<CompteAgence> {
    return this.http.put<CompteAgence>(`${this.base}/comptes/${id}`, r);
  }
}
