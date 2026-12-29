import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';

export interface LigneType {
  type: string;
  libelle: string;
  description: string;
  module?: string | null;
  whatsapp: boolean;
  email: boolean;
  /** Rappels d'abonnement : l'e-mail part toujours. */
  emailObligatoire?: boolean;
}

export interface VuePreferences {
  numeroWhatsapp?: string | null;
  /** Numero confirme par le code recu : seul un numero confirme recoit les WhatsApp. */
  numeroVerifie: boolean;
  whatsappBranche: boolean;
  emails: string[];
  types: LigneType[];
}

/** Notifications que l'entreprise recoit, et confirmation de son numero WhatsApp. */
@Injectable({ providedIn: 'root' })
export class PreferencesNotificationsService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/notifications/preferences`;

  lire(): Observable<VuePreferences> {
    return this.http.get<VuePreferences>(this.base);
  }

  enregistrer(types: Pick<LigneType, 'type' | 'whatsapp' | 'email'>[]): Observable<VuePreferences> {
    return this.http.put<VuePreferences>(this.base, { types });
  }

  demanderCode(): Observable<{ numero: string }> {
    return this.http.post<{ numero: string }>(`${this.base}/verification`, null);
  }

  confirmerCode(code: string): Observable<VuePreferences> {
    return this.http.post<VuePreferences>(`${this.base}/verification/confirmation`, { code });
  }

  essai(): Observable<void> {
    return this.http.post<void>(`${this.base}/essai`, null);
  }
}
