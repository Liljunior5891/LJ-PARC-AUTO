import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';

export interface ReglageWhatsApp {
  actif: boolean;
  url: string;
  cleDefinie: boolean;
  session: string;
  pauseMs: number;
}

export interface EtatSession {
  statut: 'ABSENTE' | 'STOPPED' | 'STARTING' | 'SCAN_QR_CODE' | 'WORKING' | 'FAILED' | string;
  numero?: string | null;
  nom?: string | null;
}

/** Reglage du serveur WhatsApp, liaison du compte et message d'essai. */
@Injectable({ providedIn: 'root' })
export class WhatsAppPlateformeService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/plateforme/whatsapp`;

  lire(): Observable<ReglageWhatsApp> {
    return this.http.get<ReglageWhatsApp>(this.base);
  }

  enregistrer(reglage: ReglageWhatsApp & { cleApi: string }): Observable<ReglageWhatsApp> {
    return this.http.put<ReglageWhatsApp>(this.base, reglage);
  }

  session(): Observable<EtatSession> {
    return this.http.get<EtatSession>(`${this.base}/session`);
  }

  codeQr(): Observable<{ mimetype: string; data: string }> {
    return this.http.get<{ mimetype: string; data: string }>(`${this.base}/session/qr`);
  }

  demarrer(): Observable<void> {
    return this.http.post<void>(`${this.base}/session/demarrer`, null);
  }

  deconnecter(): Observable<void> {
    return this.http.post<void>(`${this.base}/session/deconnecter`, null);
  }

  essayer(telephone: string): Observable<void> {
    return this.http.post<void>(`${this.base}/essai`, { telephone });
  }
}
