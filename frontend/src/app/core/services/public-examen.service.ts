import { HttpBackend, HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { ConcoursPublic, DemandeInscription, SuiviInscription, VerificationCertificat } from '../models/examen';

/** Pages publiques de Nova Examen (sans compte) : concours ouverts et verification des certificats. */
@Injectable({ providedIn: 'root' })
export class PublicExamenService {
  private readonly http = new HttpClient(inject(HttpBackend));
  private readonly base = `${environment.apiUrl}/public`;

  private concoursDe(code: string): string {
    return `${this.base}/examen/etablissements/${encodeURIComponent(code.trim())}/concours`;
  }

  etablissement(code: string): Observable<{ code: string; nom: string }> {
    return this.http.get<{ code: string; nom: string }>(`${this.base}/examen/etablissements/${encodeURIComponent(code.trim())}`);
  }

  concours(code: string): Observable<ConcoursPublic[]> {
    return this.http.get<ConcoursPublic[]>(this.concoursDe(code));
  }

  unConcours(code: string, id: number): Observable<ConcoursPublic> {
    return this.http.get<ConcoursPublic>(`${this.concoursDe(code)}/${id}`);
  }

  inscrire(code: string, id: number, d: DemandeInscription): Observable<SuiviInscription> {
    return this.http.post<SuiviInscription>(`${this.concoursDe(code)}/${id}/inscriptions`, {
      ...d,
      dateNaissance: d.dateNaissance || null,
      reseau: d.reseau || null
    });
  }

  suivi(code: string, jeton: string): Observable<SuiviInscription> {
    return this.http.get<SuiviInscription>(`${this.concoursDe(code)}/suivi/${encodeURIComponent(jeton)}`);
  }

  verifier(code: string): Observable<VerificationCertificat> {
    return this.http.get<VerificationCertificat>(`${this.base}/certificats/${encodeURIComponent(code.trim())}`);
  }
}
