import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { AlerteAgence, TableauBordAgences } from '../models/agences';
import { parametres } from './parametres';

/** Les chiffres et les alertes du tableau de bord des agences. */
@Injectable({ providedIn: 'root' })
export class TableauBordAgencesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/agences`;

  tableauBord(f: { agenceId?: number | null; du?: string; au?: string; serviceId?: number | null; reseauId?: number | null;
                   caissierId?: number | null }): Observable<TableauBordAgences> {
    return this.http.get<TableauBordAgences>(`${this.base}/tableau-bord`, { params: parametres(f) });
  }

  alertes(agenceId?: number | null): Observable<AlerteAgence[]> {
    return this.http.get<AlerteAgence[]>(`${this.base}/alertes`, { params: parametres({ agenceId }) });
  }
}
