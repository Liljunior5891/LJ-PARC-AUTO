import { HttpRequest, HttpResponse, provideHttpClient, withInterceptors } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { Observable, Subject, of } from 'rxjs';
import { AuthService } from '../auth/auth.service';
import { BonRetrait } from '../models/lieux';
import { MESSAGE_ANNULATION } from '../operation/operation.interceptor';
import { AgencesHorsLigneService, erreurReseau } from './agences-hors-ligne.service';
import { RetraitsHorsLigneService } from './retraits-hors-ligne.service';

const FILE = 'agences.horsligne.file.1';
const operation = (cle: string) => ({ cle, type: 'DEPENSE', saisieLe: '', resume: cle, donnees: {} });

describe('files hors ligne', () => {
  let utilisateur: { id: number; email: string };
  let envois: any[][];
  /** Reponse du serveur a un envoi : tout est enregistre, sauf essai contraire. */
  let repondre: (corps: any[]) => Observable<unknown>;

  beforeEach(() => {
    localStorage.clear();
    utilisateur = { id: 1, email: 'awa' };
    envois = [];
    repondre = (corps) => of(corps.map((o) => ({ cle: o.cle, statut: 'ENREGISTREE' })));
    TestBed.configureTestingModule({ providers: [
      { provide: AuthService, useValue: { utilisateur: () => utilisateur, connecte: () => true } },
      provideHttpClient(withInterceptors([(r: HttpRequest<unknown>) => {
        if (r.method === 'GET') {
          return of(new HttpResponse({ status: 200, body: [] }));
        }
        envois.push(r.body as any[]);
        return new Observable<HttpResponse<unknown>>((s) => repondre(r.body as any[]).subscribe((body) => {
          s.next(new HttpResponse({ status: 200, body }));
          s.complete();
        }));
      }]))
    ] });
  });
  afterEach(() => localStorage.clear());

  it('ne prend pas un refus de confirmation pour une coupure', () => {
    expect(erreurReseau({ status: 0, error: { message: MESSAGE_ANNULATION } })).toBeFalse();
    expect(erreurReseau({ status: 0, error: new ProgressEvent('error') })).toBeTrue();
    expect(erreurReseau({ status: 503, error: { code: 'MAINTENANCE' } })).toBeTrue();
  });

  it('envoie une longue file par paquets, jusqu\'au bout', () => {
    localStorage.setItem(FILE, JSON.stringify(Array.from({ length: 230 }, (_, i) => operation(`k${i}`))));
    TestBed.inject(AgencesHorsLigneService).envoyer();
    expect(envois.map((e) => e.length)).toEqual([50, 50, 50, 50, 30]);
    expect(JSON.parse(localStorage.getItem(FILE)!)).toEqual([]);
  });

  it('garde les operations ajoutees par un autre onglet', () => {
    const service = TestBed.inject(AgencesHorsLigneService);
    service.ajouter('DEPENSE', {}, 'ici', 'a');
    localStorage.setItem(FILE, JSON.stringify([operation('a'), operation('autre')]));
    service.ajouter('DEPENSE', {}, 'ici', 'b');
    expect(JSON.parse(localStorage.getItem(FILE)!).map((o: any) => o.cle)).toEqual(['a', 'autre', 'b']);
  });

  it('separe les remises de deux magasiniers sur le meme appareil', () => {
    const service = TestBed.inject(RetraitsHorsLigneService);
    const bon = { id: 7, lignes: [] } as unknown as BonRetrait;
    service.mettreEnAttente(bon, [{ ligneId: 1, quantite: 2 }], null, null, 'cle-en-ligne');
    expect(service.enAttente()[0].cle).toBe('cle-en-ligne');

    utilisateur = { id: 2, email: 'kossi' };
    service.envoyer();
    expect(envois).toEqual([]);
    expect(service.enAttente()).toEqual([]);

    // Awa revient ; Kossi se connecte pendant que l'envoi attend sa reponse.
    utilisateur = { id: 1, email: 'awa' };
    const reponse = new Subject<unknown>();
    repondre = () => reponse;
    service.envoyer();
    expect(envois.length).toBe(1);
    utilisateur = { id: 2, email: 'kossi' };
    reponse.next([{ cle: 'cle-en-ligne', statut: 'ENREGISTREE' }]);
    expect(localStorage.getItem('pdv.retraits.kossi.file')).toBeNull();
    expect(JSON.parse(localStorage.getItem('pdv.retraits.awa.file')!).length).toBe(1);
  });
});
