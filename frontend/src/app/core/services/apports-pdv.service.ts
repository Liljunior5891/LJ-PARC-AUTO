import { HttpClient, HttpContext, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { ApportPdv, FormulaireApport, SaisieApport, SyntheseApports } from '../models/apports-pdv';
import { SANS_SUIVI } from '../operation/operation.interceptor';

/** Apports de fonds des associes au point de vente (administrateur). */
@Injectable({ providedIn: 'root' })
export class ApportsPdvService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/pdv/apports`;

  lister(du: string, au: string): Observable<SyntheseApports> {
    return this.http.get<SyntheseApports>(this.base, { params: new HttpParams().set('du', du).set('au', au) });
  }

  formulaire(): Observable<FormulaireApport> {
    return this.http.get<FormulaireApport>(`${this.base}/formulaire`);
  }

  enregistrer(saisie: SaisieApport): Observable<ApportPdv> {
    return this.http.post<ApportPdv>(this.base, saisie);
  }

  annuler(id: number, motif: string): Observable<ApportPdv> {
    return this.http.post<ApportPdv>(`${this.base}/${id}/annulation`, { motif });
  }

  /** La piece suit la saisie deja confirmee : pas de seconde confirmation. */
  joindrePiece(id: number, fichier: File): Observable<ApportPdv> {
    const form = new FormData();
    form.append('fichier', fichier);
    return this.http.post<ApportPdv>(`${this.base}/${id}/piece`, form, { context: new HttpContext().set(SANS_SUIVI, true) });
  }

  piece(id: number): Observable<Blob> {
    return this.http.get(`${this.base}/${id}/piece`, { responseType: 'blob' });
  }
}
