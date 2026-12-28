import { HttpClient, HttpContext } from '@angular/common/http';
import { SANS_SUIVI } from '../operation/operation.interceptor';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Page } from '../models/models';
import { MouvementAgence, RequeteMouvement, StatutMouvement } from '../models/agences';
import { parametres } from './parametres';

/** Les mouvements d'argent entre comptes et leur piece jointe. */
@Injectable({ providedIn: 'root' })
export class MouvementsAgencesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/agences`;

  mouvements(f: { agenceId?: number | null; statut?: StatutMouvement | ''; type?: string; du?: string; au?: string },
             page: number): Observable<Page<MouvementAgence>> {
    return this.http.get<Page<MouvementAgence>>(`${this.base}/mouvements`, { params: parametres(f).set('page', page).set('size', 30) });
  }

  creerMouvement(r: RequeteMouvement): Observable<MouvementAgence> {
    return this.http.post<MouvementAgence>(`${this.base}/mouvements`, r);
  }

  validerMouvement(id: number): Observable<MouvementAgence> {
    return this.http.post<MouvementAgence>(`${this.base}/mouvements/${id}/validation`, {});
  }

  rejeterMouvement(id: number, motif: string): Observable<MouvementAgence> {
    return this.http.post<MouvementAgence>(`${this.base}/mouvements/${id}/rejet`, { motif });
  }

  annulerMouvement(id: number, motif: string): Observable<MouvementAgence> {
    return this.http.post<MouvementAgence>(`${this.base}/mouvements/${id}/annulation`, { motif });
  }

  /** La piece suit la saisie deja confirmee : pas de seconde confirmation. */
  joindrePieceMouvement(id: number, fichier: File): Observable<MouvementAgence> {
    const form = new FormData();
    form.append('fichier', fichier);
    return this.http.post<MouvementAgence>(`${this.base}/mouvements/${id}/piece`, form,
      { context: new HttpContext().set(SANS_SUIVI, true) });
  }

  pieceMouvement(id: number): Observable<Blob> {
    return this.http.get(`${this.base}/mouvements/${id}/piece`, { responseType: 'blob' });
  }
}
