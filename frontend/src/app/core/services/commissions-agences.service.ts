import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Page } from '../models/models';
import { AttenteOperateur, CommissionAttente, VersementCommission } from '../models/agences';
import { parametres } from './parametres';

/** Les commissions dues par les operateurs, rapprochees de leurs versements. */
@Injectable({ providedIn: 'root' })
export class CommissionsAgencesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/agences`;

  attentesCommissions(agenceId?: number | null): Observable<AttenteOperateur[]> {
    return this.http.get<AttenteOperateur[]>(`${this.base}/rapprochement/attentes`, { params: parametres({ agenceId }) });
  }

  commissionsEnAttente(agenceId: number, serviceId: number, page: number, du?: string, au?: string): Observable<Page<CommissionAttente>> {
    return this.http.get<Page<CommissionAttente>>(`${this.base}/rapprochement/commissions`,
      { params: parametres({ agenceId, serviceId, du, au }).set('page', page).set('size', 50) });
  }

  versementsCommissions(agenceId: number | null, serviceId: number | null, page: number): Observable<Page<VersementCommission>> {
    return this.http.get<Page<VersementCommission>>(`${this.base}/rapprochement/versements`,
      { params: parametres({ agenceId, serviceId }).set('page', page).set('size', 30) });
  }

  enregistrerVersement(r: { agenceId: number; serviceId: number; transactionIds?: number[]; du?: string; au?: string; montantVerse: number;
                            compteId: number; referenceOperateur?: string; observations?: string }): Observable<VersementCommission> {
    return this.http.post<VersementCommission>(`${this.base}/rapprochement/versements`, r);
  }

  annulerVersement(id: number, motif: string): Observable<VersementCommission> {
    return this.http.post<VersementCommission>(`${this.base}/rapprochement/versements/${id}/annulation`, { motif });
  }
}
