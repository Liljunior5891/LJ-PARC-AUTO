import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Page } from '../models/models';
import { AgencesHorsLigneService } from './agences-hors-ligne.service';
import { EtatCaisses, LigneBillettageAgence, SessionCaisseAgence } from '../models/agences';

/** L'ouverture, le comptage et la fermeture des caisses. */
@Injectable({ providedIn: 'root' })
export class CaissesAgencesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/agences`;
  /** Copies locales des lectures utiles a la saisie hors ligne. */
  private readonly horsLigne = inject(AgencesHorsLigneService);

  etatCaisses(agenceId: number): Observable<EtatCaisses> {
    return this.http.get<EtatCaisses>(`${this.base}/caisses`, { params: new HttpParams().set('agenceId', agenceId) });
  }

  /** Caisse ouverte de l'utilisateur dans l'agence ; null s'il n'en a pas (reponse 204). */
  maSession(agenceId: number): Observable<SessionCaisseAgence | null> {
    return this.horsLigne.avecCopie('ma-session.' + agenceId, this.http.get<SessionCaisseAgence>(`${this.base}/caisses/ma-session`,
      { params: new HttpParams().set('agenceId', agenceId), observe: 'response' }).pipe(map((r) => r.body ?? null)));
  }

  sessionsCaisse(agenceId: number | null, page: number): Observable<Page<SessionCaisseAgence>> {
    let params = new HttpParams().set('page', page).set('size', 30);
    if (agenceId) {
      params = params.set('agenceId', agenceId);
    }
    return this.http.get<Page<SessionCaisseAgence>>(`${this.base}/caisses/sessions`, { params });
  }

  ouvrirCaisse(agenceId: number, caissierId: number, billettage: LigneBillettageAgence[] | null,
               montant: number | null = null): Observable<SessionCaisseAgence> {
    return this.http.post<SessionCaisseAgence>(`${this.base}/caisses/sessions`, { agenceId, caissierId, billettage, montant });
  }

  /** Le caissier compte son tiroir et soumet la fermeture de sa caisse. */
  soumettreCaisse(id: number, billettage: LigneBillettageAgence[] | null, justification?: string,
                  montant: number | null = null): Observable<SessionCaisseAgence> {
    return this.http.post<SessionCaisseAgence>(`${this.base}/caisses/sessions/${id}/soumission`, { billettage, justification, montant });
  }

  /** Le superviseur refuse le comptage soumis : la caisse est rouverte au caissier. */
  rejeterCaisse(id: number, motif: string): Observable<SessionCaisseAgence> {
    return this.http.post<SessionCaisseAgence>(`${this.base}/caisses/sessions/${id}/rejet`, { motif });
  }

  /** Ferme la caisse (directement) ou valide le comptage soumis par le caissier. */
  fermerCaisse(id: number, billettage: LigneBillettageAgence[] | null, justification?: string,
               montant: number | null = null): Observable<SessionCaisseAgence> {
    return this.http.post<SessionCaisseAgence>(`${this.base}/caisses/sessions/${id}/fermeture`, { billettage, justification, montant });
  }
}
