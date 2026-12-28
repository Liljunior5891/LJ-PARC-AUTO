import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Page } from '../models/models';
import { Cloture, ClotureAFaire, PreparationCloture } from '../models/agences';
import { parametres } from './parametres';

/** Les clotures de journee. */
@Injectable({ providedIn: 'root' })
export class CloturesAgencesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/agences`;

  preparationCloture(agenceId: number, journee?: string): Observable<PreparationCloture> {
    let params = new HttpParams().set('agenceId', agenceId);
    if (journee) {
      params = params.set('journee', journee);
    }
    return this.http.get<PreparationCloture>(`${this.base}/clotures/preparation`, { params });
  }

  clotures(agenceId: number | null, page: number): Observable<Page<Cloture>> {
    return this.http.get<Page<Cloture>>(`${this.base}/clotures`, { params: parametres({ agenceId }).set('page', page).set('size', 30) });
  }

  cloturesAFaire(agenceId?: number | null): Observable<ClotureAFaire[]> {
    return this.http.get<ClotureAFaire[]>(`${this.base}/clotures/a-faire`, { params: parametres({ agenceId }) });
  }

  soumettreCloture(agenceId: number, journee: string, lignes: { compteId: number; soldeReel: number | null; justification?: string }[],
                   observations?: string): Observable<Cloture> {
    return this.http.post<Cloture>(`${this.base}/clotures`, { agenceId, journee, lignes, observations });
  }

  validerCloture(id: number): Observable<Cloture> {
    return this.http.post<Cloture>(`${this.base}/clotures/${id}/validation`, {});
  }

  rejeterCloture(id: number, motif: string): Observable<Cloture> {
    return this.http.post<Cloture>(`${this.base}/clotures/${id}/rejet`, { motif });
  }

  rouvrirCloture(id: number, motif: string): Observable<Cloture> {
    return this.http.post<Cloture>(`${this.base}/clotures/${id}/reouverture`, { motif });
  }
}
