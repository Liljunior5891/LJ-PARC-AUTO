import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { VueReversementsPlateforme } from '../models/reversements';

/** Reversements et remboursements que Nova regle aux entreprises et aux clients. */
@Injectable({ providedIn: 'root' })
export class ReversementsPlateformeService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/plateforme/reversements`;

  lire(): Observable<VueReversementsPlateforme> {
    return this.http.get<VueReversementsPlateforme>(this.base);
  }

  fixerCommission(taux: number): Observable<VueReversementsPlateforme> {
    return this.http.put<VueReversementsPlateforme>(`${this.base}/commission`, { taux });
  }

  payer(id: number, reference: string): Observable<VueReversementsPlateforme> {
    return this.http.post<VueReversementsPlateforme>(`${this.base}/${id}/payer`, { reference });
  }

  refuser(id: number, motif: string): Observable<VueReversementsPlateforme> {
    return this.http.post<VueReversementsPlateforme>(`${this.base}/${id}/refuser`, { motif });
  }

  rembourserCommande(id: number, reference: string): Observable<VueReversementsPlateforme> {
    return this.http.post<VueReversementsPlateforme>(`${this.base}/remboursements/${id}`, { reference });
  }

  rembourserPaiement(paiement: string, reference: string): Observable<VueReversementsPlateforme> {
    return this.http.post<VueReversementsPlateforme>(`${this.base}/paiements/${paiement}/rembourser`, { reference });
  }
}
