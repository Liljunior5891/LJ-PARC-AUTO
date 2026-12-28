import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Rapport } from '../models/rapport';
import { FichierRecu } from './rapport.service';
import { RapportAgenceCatalogue } from '../models/agences';
import { parametres } from './parametres';

/** Les rapports des agences et leur export. */
@Injectable({ providedIn: 'root' })
export class RapportsAgencesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/agences`;

  rapportsCatalogue(): Observable<RapportAgenceCatalogue[]> {
    return this.http.get<RapportAgenceCatalogue[]>(`${this.base}/rapports`);
  }

  rapport(type: string, f: { agenceId?: number | null; du?: string; au?: string }): Observable<Rapport> {
    return this.http.get<Rapport>(`${this.base}/rapports/${type}`, { params: parametres(f) });
  }

  exporterRapport(type: string, format: 'xlsx' | 'pdf' | 'csv', f: { agenceId?: number | null; du?: string; au?: string }): Observable<FichierRecu> {
    return this.http.get(`${this.base}/rapports/${type}/export`, {
      params: parametres(f).set('format', format), responseType: 'blob', observe: 'response'
    }).pipe(map((r) => {
      const entete = r.headers.get('Content-Disposition') ?? '';
      const nom = /filename\*?=(?:UTF-8'')?"?([^";]+)"?/i.exec(entete)?.[1] ?? `rapport.${format}`;
      return { nom: decodeURIComponent(nom), contenu: r.body ?? new Blob() };
    }));
  }
}
