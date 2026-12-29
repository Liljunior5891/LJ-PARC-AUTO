import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';

export interface LigneNotification {
  id: number;
  entrepriseId?: number | null;
  entrepriseNom?: string | null;
  canal: 'EMAIL' | 'SMS' | 'WHATSAPP';
  destinataire: string;
  sujet?: string | null;
  texte: string;
  motif: string;
  statut: 'EN_ATTENTE' | 'ENVOYE' | 'SIMULE' | 'ECHEC' | 'ABANDONNE';
  fournisseur?: string | null;
  tentatives: number;
  erreur?: string | null;
  creeLe: string;
  envoyeLe?: string | null;
}

export interface EtatFournisseurs {
  emailBranche: boolean;
  smsBranche: boolean;
  whatsappBranche: boolean;
}

/** Messages partis de la plateforme et etat de leurs fournisseurs. */
@Injectable({ providedIn: 'root' })
export class NotificationsPlateformeService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/plateforme/notifications`;

  etat(): Observable<EtatFournisseurs> {
    return this.http.get<EtatFournisseurs>(`${this.base}/etat`);
  }

  liste(canal: string, statut: string): Observable<LigneNotification[]> {
    return this.http.get<LigneNotification[]>(this.base, { params: { ...(canal && { canal }), ...(statut && { statut }) } });
  }

  renvoyer(id: number): Observable<void> {
    return this.http.post<void>(`${this.base}/${id}/renvoi`, null);
  }
}
