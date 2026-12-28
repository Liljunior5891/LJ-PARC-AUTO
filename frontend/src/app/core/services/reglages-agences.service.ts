import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { ReglagesAgences } from '../models/agences';

/** Les reglages du module Agences. */
@Injectable({ providedIn: 'root' })
export class ReglagesAgencesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/agences`;

  reglages(): Observable<ReglagesAgences> {
    return this.http.get<ReglagesAgences>(`${this.base}/reglages`);
  }

  enregistrerReglages(r: ReglagesAgences): Observable<ReglagesAgences> {
    return this.http.put<ReglagesAgences>(`${this.base}/reglages`, r);
  }
}
