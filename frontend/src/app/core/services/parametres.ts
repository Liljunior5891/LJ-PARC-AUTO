import { HttpParams } from '@angular/common/http';

/** Filtres d'une liste en parametres d'adresse ; les filtres vides ne partent pas. */
export function parametres(f: object): HttpParams {
  let params = new HttpParams();
  Object.entries(f).forEach(([cle, valeur]) => {
    if (valeur !== null && valeur !== undefined && valeur !== '') {
      params = params.set(cle, String(valeur));
    }
  });
  return params;
}
