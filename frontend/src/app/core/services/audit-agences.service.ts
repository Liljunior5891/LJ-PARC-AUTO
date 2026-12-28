import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Page } from '../models/models';
import { LigneAudit } from '../models/agences';
import { parametres } from './parametres';

/** Le journal de ce qui a ete fait dans les agences. */
@Injectable({ providedIn: 'root' })
export class AuditAgencesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/agences`;

  audit(f: { agenceId?: number | null; du?: string; au?: string; objet?: string; q?: string }, page: number): Observable<Page<LigneAudit>> {
    return this.http.get<Page<LigneAudit>>(`${this.base}/audit`, { params: parametres(f).set('page', page).set('size', 40) });
  }
}
