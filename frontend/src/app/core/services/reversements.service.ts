import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { MoyenReversement, VueReversementsEntreprise } from '../models/reversements';

/** Reversements demandes a Nova par l'entreprise pour ses ventes en ligne. */
@Injectable({ providedIn: 'root' })
export class ReversementsService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/marketplace/reversements`;

  lire(): Observable<VueReversementsEntreprise> {
    return this.http.get<VueReversementsEntreprise>(this.base);
  }

  demander(montant: number, moyen: MoyenReversement, coordonnees: string): Observable<VueReversementsEntreprise> {
    return this.http.post<VueReversementsEntreprise>(this.base, { montant, moyen, coordonnees });
  }

  annuler(id: number): Observable<VueReversementsEntreprise> {
    return this.http.delete<VueReversementsEntreprise>(`${this.base}/${id}`);
  }
}
