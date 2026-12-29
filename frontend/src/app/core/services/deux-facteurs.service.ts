import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';

export interface Etat { actif: boolean; codesSecoursRestants: number; }

export interface Preparation { secret: string; adresse: string; codeQrSvg: string; }

/** Double authentification du compte connecte. */
@Injectable({ providedIn: 'root' })
export class DeuxFacteursService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/auth/deux-facteurs`;

  etat(): Observable<Etat> {
    return this.http.get<Etat>(this.base);
  }

  preparer(): Observable<Preparation> {
    return this.http.post<Preparation>(`${this.base}/preparation`, null);
  }

  activer(code: string): Observable<{ codesSecours: string[] }> {
    return this.http.post<{ codesSecours: string[] }>(`${this.base}/activation`, { code });
  }

  desactiver(motDePasse: string, code: string): Observable<void> {
    return this.http.post<void>(`${this.base}/desactivation`, { motDePasse, code });
  }
}
