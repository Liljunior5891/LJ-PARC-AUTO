import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { catchError, throwError } from 'rxjs';

/** Message quand le serveur n'a pas pu repondre lui-meme (connexion, redemarrage, proxy). */
export function messageSansReponse(status: number): string {
  if (status === 0) {
    return "Pas de connexion au serveur : vérifiez votre connexion internet, puis réessayez.";
  }
  if (status === 413) {
    return 'Envoi trop lourd : choisissez un fichier ou une photo plus petite, puis réessayez.';
  }
  if (status === 502 || status === 503 || status === 504) {
    return 'Le serveur redémarre ou est momentanément indisponible : réessayez dans une minute.';
  }
  if (status === 404) {
    return "Adresse introuvable sur le serveur : rechargez la page (l'application a peut-être été mise à jour).";
  }
  return `Le serveur a refusé l'opération (erreur ${status}) : réessayez ; si elle se répète, signalez-la à l'assistance.`;
}

/**
 * Toute erreur sans message lisible du serveur (page HTML du proxy, coupure reseau) recoit
 * un message clair, pour que chaque ecran affiche autre chose que son texte generique.
 */
export const erreurInterceptor: HttpInterceptorFn = (req, next) =>
  next(req).pipe(
    catchError((e: HttpErrorResponse) => {
      const corps = e.error;
      const binaire = corps instanceof Blob || corps instanceof ArrayBuffer;
      if (binaire || (corps && typeof corps === 'object' && typeof corps.message === 'string' && corps.message)) {
        return throwError(() => e);
      }
      return throwError(() => new HttpErrorResponse({
        error: { message: messageSansReponse(e.status) },
        headers: e.headers,
        status: e.status,
        statusText: e.statusText,
        url: e.url ?? undefined
      }));
    })
  );
