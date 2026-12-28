import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { MembrePersonnel } from '../models/pdv';
import { Agence, RequeteAgence } from '../models/agences';

/** Les agences de l'entreprise et leur personnel. */
@Injectable({ providedIn: 'root' })
export class AgencesService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/agences`;

  agences(): Observable<Agence[]> {
    return this.http.get<Agence[]>(this.base);
  }

  personnel(): Observable<MembrePersonnel[]> {
    return this.http.get<MembrePersonnel[]>(`${this.base}/personnel`);
  }

  creerAgence(r: RequeteAgence): Observable<Agence> {
    return this.http.post<Agence>(this.base, r);
  }

  modifierAgence(id: number, r: RequeteAgence): Observable<Agence> {
    return this.http.put<Agence>(`${this.base}/${id}`, r);
  }
}
