import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { CreditAgence, TypeCredit } from '../models/agences';
import { parametres } from './parametres';

/** Les credits et leurs remboursements. */
@Injectable({ providedIn: 'root' })
export class CreditsAgencesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/agences`;

  credits(agenceId?: number | null, statut?: string): Observable<CreditAgence[]> {
    return this.http.get<CreditAgence[]>(`${this.base}/credits`, { params: parametres({ agenceId, statut }) });
  }

  creerCredit(r: { agenceId: number; type: TypeCredit; libelle: string; tiersNom: string; tiersTelephone?: string; montant: number;
                   dateDebut?: string; dateEcheance?: string; tauxInteret?: number | null; compteId?: number | null;
                   remboursable?: boolean; observations?: string; echeances?: { datePrevue: string; montant: number }[] }): Observable<CreditAgence> {
    return this.http.post<CreditAgence>(`${this.base}/credits`, r);
  }

  rembourserCredit(id: number, r: { capital: number; interets?: number; compteId: number; observations?: string }): Observable<CreditAgence> {
    return this.http.post<CreditAgence>(`${this.base}/credits/${id}/remboursements`, r);
  }

  annulerRemboursement(id: number, motif: string): Observable<CreditAgence> {
    return this.http.post<CreditAgence>(`${this.base}/credits/remboursements/${id}/annulation`, { motif });
  }
}
