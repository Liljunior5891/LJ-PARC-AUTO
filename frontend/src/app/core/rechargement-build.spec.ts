import { scriptPrincipal } from './services/etat-plateforme.service';
import { estEcranIntrouvable } from './rechargement-build';

describe('protection contre un ancien build', () => {
  it('reconnait le script principal a empreinte', () => {
    expect(scriptPrincipal('<script src="main-AB12CD34.js" type="module"></script>')).toBe('main-AB12CD34.js');
    expect(scriptPrincipal('<script src="main.js" type="module"></script>')).toBeNull();
  });

  it("reconnait l'echec de chargement d'un ecran", () => {
    expect(estEcranIntrouvable(new TypeError('Failed to fetch dynamically imported module: https://x/chunk-ABCD.js'))).toBeTrue();
    expect(estEcranIntrouvable(new TypeError("Expected a JavaScript module script but the server responded with a MIME type of \"text/html\""))).toBeTrue();
    expect(estEcranIntrouvable(new Error('Http failure response'))).toBeFalse();
  });
});
