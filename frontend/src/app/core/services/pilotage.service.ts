import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { Rapport } from '../models/rapport';
import { FichierRecu } from './rapport.service';
import { environment } from '../../../environments/environment';
import {
  EvolutionMensuelle,
  FicheSynthese,
  Kpi,
  Notification,
  RapportDisponible,
  RapportPdfDisponible,
  SyntheseNotifications
} from '../models/pilotage';

@Injectable({ providedIn: 'root' })
export class PilotageService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/pilotage`;

  /** Indicateurs de direction (chapitre 41). */
  kpi(debut?: string, fin?: string): Observable<Kpi> {
    return this.http.get<Kpi>(`${this.base}/kpi`, { params: this.periode(debut, fin) });
  }

  /** Fiche synthetique d'un camion (chapitre 36). */
  synthese(camionId: number, debut?: string, fin?: string): Observable<FicheSynthese> {
    return this.http.get<FicheSynthese>(`${this.base}/camions/${camionId}/synthese`, {
      params: this.periode(debut, fin)
    });
  }

  /** Serie mensuelle recettes / depenses (remarque 6). */
  evolution(mois = 6): Observable<EvolutionMensuelle[]> {
    return this.http.get<EvolutionMensuelle[]>(`${this.base}/evolution`, {
      params: new HttpParams().set('mois', mois)
    });
  }

  notifications(joursAlerte = 30): Observable<Notification[]> {
    return this.http.get<Notification[]>(`${this.base}/notifications`, {
      params: new HttpParams().set('joursAlerte', joursAlerte)
    });
  }

  syntheseNotifications(joursAlerte = 30): Observable<SyntheseNotifications> {
    return this.http.get<SyntheseNotifications>(`${this.base}/notifications/synthese`, {
      params: new HttpParams().set('joursAlerte', joursAlerte)
    });
  }

  rapports(): Observable<RapportDisponible[]> {
    return this.http.get<RapportDisponible[]>(`${this.base}/rapports`);
  }

  /** Telecharge un rapport CSV et declenche l'enregistrement du fichier. */
  telechargerRapport(type: string, debut: string, fin: string): Observable<Blob> {
    return this.http.get(`${this.base}/rapports/${type}`, {
      params: new HttpParams().set('debut', debut).set('fin', fin),
      responseType: 'blob'
    });
  }

  /** Catalogue des rapports editables en PDF (chapitre 35). */
  /** Rapport a l'ecran (indicateurs et tableau), sur le modele du point de vente et des agences. */
  rapportEcran(type: string, debut: string, fin: string, camionId: number | null): Observable<Rapport> {
    return this.http.get<Rapport>(`${this.base}/rapports-ecran/${type}`, { params: this.paramsEcran(debut, fin, camionId) });
  }

  /** Export Excel ou CSV du tableau affiche. */
  exporterRapportEcran(type: string, format: 'xlsx' | 'csv', debut: string, fin: string, camionId: number | null): Observable<FichierRecu> {
    return this.http.get(`${this.base}/rapports-ecran/${type}/export`, {
      params: this.paramsEcran(debut, fin, camionId).set('format', format), responseType: 'blob', observe: 'response'
    }).pipe(map((r) => {
      const entete = r.headers.get('Content-Disposition') ?? '';
      const nom = /filename\*?=(?:UTF-8'')?"?([^";]+)"?/i.exec(entete)?.[1] ?? `rapport.${format}`;
      return { nom: decodeURIComponent(nom), contenu: r.body ?? new Blob() };
    }));
  }

  private paramsEcran(debut: string, fin: string, camionId: number | null): HttpParams {
    const params = new HttpParams().set('debut', debut).set('fin', fin);
    return camionId ? params.set('camionId', camionId) : params;
  }

  rapportsPdf(): Observable<RapportPdfDisponible[]> {
    return this.http.get<RapportPdfDisponible[]>(`${this.base}/rapports-pdf`);
  }

  /**
   * Edition PDF d'un rapport.
   *
   * @param camionIds selection facultative ; vide signifie tout le parc
   */
  telechargerRapportPdf(
    type: string,
    debut: string,
    fin: string,
    camionIds: number[] = []
  ): Observable<Blob> {
    let params = new HttpParams().set('debut', debut).set('fin', fin);
    for (const camionId of camionIds) {
      params = params.append('camionIds', camionId);
    }
    return this.http.get(`${this.base}/rapports-pdf/${type}`, { params, responseType: 'blob' });
  }

  private periode(debut?: string, fin?: string): HttpParams {
    let params = new HttpParams();
    if (debut) {
      params = params.set('debut', debut);
    }
    if (fin) {
      params = params.set('fin', fin);
    }
    return params;
  }
}
