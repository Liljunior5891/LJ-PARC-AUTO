import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';

export interface ParametresPlateforme {
  inscriptionConfirmationEmail: boolean;
  serveurEmailConfigure: boolean;
}

/** Parametrage general de la plateforme. */
@Injectable({ providedIn: 'root' })
export class ParametresPlateformeService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/plateforme/parametres`;

  lire(): Observable<ParametresPlateforme> {
    return this.http.get<ParametresPlateforme>(this.base);
  }

  confirmerInscriptions(inscriptionConfirmationEmail: boolean): Observable<ParametresPlateforme> {
    return this.http.put<ParametresPlateforme>(this.base, { inscriptionConfirmationEmail });
  }
}
