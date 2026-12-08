import { HttpClient } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { CanMatchFn, Router } from '@angular/router';
import { Observable, catchError, map, of, shareReplay, tap } from 'rxjs';
import { environment } from '../../../environments/environment';
import { AuthService } from '../auth/auth.service';
import { CodeModule } from '../models/models';

/**
 * Nova sert-il le service en ligne, ou est-il installe sur le serveur d'un
 * client (installation privee) ? Dans ce cas, pas de page de presentation,
 * d'inscription, de place de marche commune ni d'abonnement.
 */
@Injectable({ providedIn: 'root' })
export class InstallationPriveeService {
  private readonly http = inject(HttpClient);

  /** Connu apres la premiere reponse ; faux d'ici la (service en ligne). */
  readonly privee = signal(false);
  /** Modules de l'installation privee ; vide sur le service en ligne. */
  readonly modules = signal<CodeModule[]>([]);

  /** Une seule question au serveur par chargement de page : la reponse ne change pas. */
  readonly privee$: Observable<boolean> = this.http
    .get<{ privee: boolean; modules: CodeModule[] }>(`${environment.apiUrl}/public/installation`)
    .pipe(
      tap((r) => {
        this.privee.set(r.privee);
        this.modules.set(r.modules ?? []);
      }),
      map((r) => r.privee),
      // Serveur injoignable : on se comporte en service en ligne, les ecrans publics restent ouverts.
      catchError(() => of(false)),
      shareReplay(1)
    );

  constructor() {
    this.privee$.subscribe();
  }

  /** Licence de l'installation (administrateur). */
  licence(): Observable<LicenceInstallation> {
    return this.http.get<LicenceInstallation>(`${environment.apiUrl}/licence`);
  }
}

export interface LicenceInstallation {
  numero: string;
  client: string;
  /** Libelles, avec le type d'activite retenu. */
  modules: string[];
  emiseLe: string;
  /** Absente : licence sans fin. */
  valableJusqu?: string | null;
}

/**
 * Pages du seul service en ligne : sur une installation privee, elles menent a
 * la connexion, ou a son accueil pour qui est deja connecte.
 */
export const serviceEnLigneGuard: CanMatchFn = () => {
  const router = inject(Router);
  const auth = inject(AuthService);
  return inject(InstallationPriveeService).privee$.pipe(
    map((privee) => (privee ? router.createUrlTree([auth.connecte() ? auth.pageAccueil() : '/connexion']) : true))
  );
};
