import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { FeteDuJour } from './etat-plateforme.service';

export interface FeteReglee extends FeteDuJour {
  libelle: string;
  lunaire: boolean;
  active: boolean;
  decalage: number;
  debut: string;
  fin: string;
  enCours: boolean;
}

/** Reglage des decors de fete par le super-administrateur. */
@Injectable({ providedIn: 'root' })
export class FetesPlateformeService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/plateforme/fetes`;

  lire(): Observable<FeteReglee[]> {
    return this.http.get<FeteReglee[]>(this.base);
  }

  regler(code: string, active: boolean, decalage: number): Observable<FeteReglee[]> {
    return this.http.put<FeteReglee[]>(`${this.base}/${code}`, { active, decalage });
  }
}
