import { HttpErrorResponse, HttpRequest, HttpResponse, provideHttpClient, withInterceptors } from '@angular/common/http';
import { EnvironmentProviders, Provider, Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { asapScheduler, observeOn, of, throwError } from 'rxjs';
import { AuthService } from '../core/auth/auth.service';
import { OperationService } from '../core/operation/operation.service';

export interface Envoi { methode: string; url: string; corps: any }

/** Texte d'une page sans sa mise en forme : espaces et separateurs de milliers dependent du navigateur. */
export const lisible = (t: string | null | undefined) => (t ?? '').replace(/[\s\u202f\u00a0]+/g, ' ').replace(/(\d),(?=\d{3})/g, '$1 ').trim();

/**
 * Ouvre un ecran comme dans le navigateur, avec un serveur simule : `repondre` donne les lectures, tout ce que
 * l'ecran envoie est garde dans `envois`. Les essais agissent sur la page, jamais sur les classes de l'ecran.
 */
export async function ouvrirPage<T>(ecran: Type<T>, o: {
  repondre: (url: string, r: HttpRequest<unknown>) => unknown;
  roles?: string[]; modules?: string[] | null; auth?: object; route?: Record<string, string>; requete?: Record<string, string>; memoire?: Record<string, string>; providers?: (Provider | EnvironmentProviders)[];
}) {
  localStorage.clear();
  Object.entries(o.memoire ?? {}).forEach(([cle, valeur]) => localStorage.setItem(cle, valeur));
  const envois: Envoi[] = [];
  const lectures: string[] = [];
  /** Le prochain appel qui correspond est refuse avec ce statut. */
  const reglage = { refus: null as RegExp | null, statut: 409 };
  const roles = o.roles ?? ['ADMIN'];
  const parametres = { paramMap: convertToParamMap(o.route ?? {}), queryParamMap: convertToParamMap(o.requete ?? {}), data: {} };
  TestBed.configureTestingModule({
    imports: [ecran],
    providers: [
      provideRouter([]),
      { provide: ActivatedRoute, useValue: { snapshot: parametres, paramMap: of(parametres.paramMap), queryParamMap: of(parametres.queryParamMap), data: of({}) } },
      provideHttpClient(withInterceptors([(r) => {
        const url = r.urlWithParams.replace(/^.*?\/api(?=\/)/, '');
        if (r.method === 'GET') { lectures.push(url); } else { envois.push({ methode: r.method, url, corps: r.body }); }
        if (reglage.refus?.test(`${r.method} ${url}`)) {
          return throwError(() => new HttpErrorResponse({ status: reglage.statut, error: { message: 'Refus du serveur' } })).pipe(observeOn(asapScheduler));
        }
        return of(new HttpResponse({ status: 200, body: structuredClone(o.repondre(url, r)) })).pipe(observeOn(asapScheduler));
      }])),
      { provide: AuthService, useValue: { connecte: () => true, estPoste: () => false, estRestauration: () => false, estMateriaux: () => false,
        aRole: (...r: string[]) => r.some((x) => roles.includes(x)), aModule: (m: string) => o.modules?.includes(m) ?? true,
        utilisateur: () => ({ id: 1, nomComplet: 'Kofi', role: roles[0] }), ...o.auth } },
      ...(o.providers ?? [])
    ]
  });
  const demander = spyOn(TestBed.inject(OperationService), 'demander').and.resolveTo(true);
  const naviguer = spyOn(TestBed.inject(Router), 'navigate').and.resolveTo(true);
  const f = TestBed.createComponent(ecran);
  const page = f.nativeElement as HTMLElement;
  // Pas de whenStable : une relecture periodique (setInterval) le ferait attendre sans fin.
  const stable = async () => { for (let i = 0; i < 4; i++) { f.detectChanges(); await new Promise((r) => setTimeout(r)); } f.detectChanges(); };
  await stable();
  const libelle = (e: Element) => lisible(e.getAttribute('aria-label') ?? e.textContent);
  /** Le dernier de la page d'abord : c'est celui de la fenetre ouverte. */
  const bouton = (texte: string, dans: ParentNode = page) => [...dans.querySelectorAll<HTMLButtonElement>('button, a')].reverse().find((b) => libelle(b).startsWith(texte));
  const cliquer = async (texte: string, dans?: ParentNode) => {
    const b = bouton(texte, dans);
    if (!b) { throw new Error(`Bouton absent : ${texte}`); }
    expect(!!b.disabled).withContext(texte).toBeFalse();
    b.click();
    await stable();
  };
  const champ = <E extends Element = HTMLInputElement>(selecteur: string) => {
    const c = [...page.querySelectorAll(selecteur)].at(-1);
    if (!c) { throw new Error(`Champ absent : ${selecteur}`); }
    return c as unknown as E;
  };
  const saisir = async (selecteur: string, valeur: string) => {
    const c = champ(selecteur);
    c.value = valeur;
    c.dispatchEvent(new Event('input'));
    c.dispatchEvent(new Event('change'));
    await stable();
  };
  const cocher = async (selecteur: string) => { champ<HTMLElement>(selecteur).click(); await stable(); };
  /** Choisit dans une liste par le libelle affiche. */
  const choisir = async (selecteur: string, texte: string) => {
    const s = champ<HTMLSelectElement>(selecteur);
    const i = [...s.options].findIndex((x) => lisible(x.textContent).startsWith(texte));
    if (i < 0) { throw new Error(`Choix absent : ${texte} dans ${[...s.options].map((x) => x.textContent)}`); }
    s.selectedIndex = i;
    s.dispatchEvent(new Event('change', { bubbles: true }));
    await stable();
  };
  const valider = async () => { champ('form').dispatchEvent(new Event('submit')); await stable(); };
  const deposer = async (selecteur: string, nom: string, type = '') => {
    const dt = new DataTransfer();
    dt.items.add(new File(['x'], nom, { type }));
    champ(selecteur).files = dt.files;
    champ(selecteur).dispatchEvent(new Event('change'));
    await stable();
  };
  const texte = () => lisible(page.textContent);
  /** Envois depuis le dernier appel, en une ligne chacun. */
  const partis = () => envois.splice(0).map((e) => [`${e.methode} ${e.url}`, e.corps]);
  return { f, page, texte, bouton, cliquer, champ, saisir, cocher, choisir, valider, deposer, envois, partis, lectures, reglage, demander, naviguer, stable };
}
