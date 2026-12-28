import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Bareme, CommissionCalculee, ControleBareme, RequeteBareme } from '../models/agences';

/** Les baremes de commission et leur simulation. */
@Injectable({ providedIn: 'root' })
export class BaremesAgencesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/agences`;

  baremes(historique = false, serviceId?: number | null): Observable<Bareme[]> {
    let params = new HttpParams().set('historique', historique);
    if (serviceId) {
      params = params.set('serviceId', serviceId);
    }
    return this.http.get<Bareme[]>(`${this.base}/baremes`, { params });
  }

  historiqueBareme(id: number): Observable<Bareme[]> {
    return this.http.get<Bareme[]>(`${this.base}/baremes/${id}/historique`);
  }

  enregistrerBareme(id: number | null, r: RequeteBareme): Observable<Bareme> {
    return id == null
      ? this.http.post<Bareme>(`${this.base}/baremes`, r)
      : this.http.put<Bareme>(`${this.base}/baremes/${id}`, r);
  }

  terminerBareme(id: number, dateFin?: string): Observable<Bareme> {
    let params = new HttpParams();
    if (dateFin) {
      params = params.set('dateFin', dateFin);
    }
    return this.http.post<Bareme>(`${this.base}/baremes/${id}/fin`, {}, { params });
  }

  chargerExemplesBaremes(): Observable<Bareme[]> {
    return this.http.post<Bareme[]>(`${this.base}/baremes/exemples`, {});
  }

  simulerCommission(serviceId: number, montant: number, typeOperationId?: number | null, reseauId?: number | null,
                    jour?: string): Observable<CommissionCalculee> {
    let params = new HttpParams().set('serviceId', serviceId).set('montant', montant);
    if (typeOperationId) {
      params = params.set('typeOperationId', typeOperationId);
    }
    if (reseauId) {
      params = params.set('reseauId', reseauId);
    }
    if (jour) {
      params = params.set('jour', jour);
    }
    return this.http.get<CommissionCalculee>(`${this.base}/baremes/simulation`, { params });
  }

  controleBaremes(): Observable<ControleBareme[]> {
    return this.http.get<ControleBareme[]>(`${this.base}/baremes/controle`);
  }
}
