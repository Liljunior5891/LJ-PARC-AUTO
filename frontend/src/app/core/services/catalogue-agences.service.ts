import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { AgencesHorsLigneService } from './agences-hors-ligne.service';
import { RequeteReseau, RequeteService, RequeteType, ServiceFinancier } from '../models/agences';

/** Les services financiers proposes, leurs reseaux et leurs types d'operation. */
@Injectable({ providedIn: 'root' })
export class CatalogueAgencesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/agences`;
  /** Copies locales des lectures utiles a la saisie hors ligne. */
  private readonly horsLigne = inject(AgencesHorsLigneService);

  catalogue(): Observable<ServiceFinancier[]> {
    return this.horsLigne.avecCopie('catalogue', this.http.get<ServiceFinancier[]>(`${this.base}/catalogue`));
  }

  categories(): Observable<string[]> {
    return this.http.get<string[]>(`${this.base}/catalogue/categories`);
  }

  enregistrerService(id: number | null, r: RequeteService): Observable<ServiceFinancier> {
    return id == null
      ? this.http.post<ServiceFinancier>(`${this.base}/catalogue/services`, r)
      : this.http.put<ServiceFinancier>(`${this.base}/catalogue/services/${id}`, r);
  }

  /** Fait d'un reseau un service a part (son propre float), comme Xpress ou Mixx. */
  detacherReseau(id: number): Observable<ServiceFinancier> {
    return this.http.post<ServiceFinancier>(`${this.base}/catalogue/reseaux/${id}/detacher`, {});
  }

  enregistrerReseau(id: number | null, r: RequeteReseau): Observable<ServiceFinancier> {
    return id == null
      ? this.http.post<ServiceFinancier>(`${this.base}/catalogue/reseaux`, r)
      : this.http.put<ServiceFinancier>(`${this.base}/catalogue/reseaux/${id}`, r);
  }

  enregistrerType(id: number | null, r: RequeteType): Observable<ServiceFinancier> {
    return id == null
      ? this.http.post<ServiceFinancier>(`${this.base}/catalogue/types`, r)
      : this.http.put<ServiceFinancier>(`${this.base}/catalogue/types/${id}`, r);
  }
}
