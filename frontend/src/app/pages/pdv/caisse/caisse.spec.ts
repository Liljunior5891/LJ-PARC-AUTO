import { HttpErrorResponse, HttpRequest, HttpResponse, provideHttpClient, withInterceptors } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { AuthService } from '../../../core/auth/auth.service';
import { OperationService } from '../../../core/operation/operation.service';
import { PdvHorsLigneService } from '../../../core/services/pdv-hors-ligne.service';
import { PdvService } from '../../../core/services/pdv.service';
import { SaisieRetourPdv } from '../../../shared/saisie-retour-pdv';
import { Caisse } from './caisse';

/** La page est comparee sans ses espaces : ils dependent de la mise en forme, pas de ce qu'elle dit. */
const sansEspaces = (texte: string) => texte.replace(/[\s\u202f\u00a0]+/g, '');

/**
 * La caisse vue de l'exterieur : on agit sur la page comme un caissier et on verifie ce qui part au
 * serveur. Rien ici ne depend du decoupage interne de l'ecran.
 */
describe('Caisse', () => {
  const ciment = { id: 1, nom: 'Ciment', code: 'ART-1', codeBarres: '11111111', prixVente: 1000, unite: 'sac', suiviStock: true, stockDisponible: 10, stockReserve: 2, categorieId: 5, actif: true };
  const pose = { id: 2, nom: 'Pose', code: 'ART-2', codeBarres: '22222222', prixVente: 500, suiviStock: false, stockDisponible: 0, stockReserve: 0 };
  const tonne = { id: 9, articleId: 1, nom: 'Tonne', coefficient: 4, prixVente: 3600, codeBarres: '99999999', actif: true };
  const client = { id: 7, code: 'C7', nom: 'Awa', typeLibelle: 'Particulier', encours: 0, encoursEchu: 0, soldeDepot: 1500, actif: true };
  const reglages = { creditActif: true, creditCaissier: true, acompteMinimum: 20, clientObligatoire: false, devisActif: true, factureA4: true, conditionnementsActifs: false, livraisonDifferee: true, venteSurArrivage: false, delaiPaiementJours: 30 };
  const devis = { id: 3, numero: 'DV-3', clientId: 7, clientNom: 'Awa', dateDevis: '2026-12-01', valableJusqu: '2026-12-31', expire: false, remise: 50, total: 1650, note: 'urgent', vendeurNom: 'Kofi',
    lignes: [{ id: 1, articleId: 1, libelle: 'Ciment', prixUnitaire: 900, quantite: 2, remise: 100, total: 1700 }] };
  const enLigne = { id: 4, numero: 'WEB-4', clientNom: 'Yao', clientTelephone: '90', modeRemiseLibelle: 'Retrait', statut: 'CONFIRMEE', statutLibelle: 'Confirmee', statutPaiement: 'PAYEE', total: 2000, lignes: [{ articleId: 1, libelle: 'Ciment', quantite: 2 }] };
  const lieux = { actif: true, lieux: [{ id: 1, nom: 'Boutique' }, { id: 2, nom: 'Depot' }], mesLieux: [] };

  async function ouvrir(options: { materiaux?: boolean; reglages?: object; lieux?: boolean; gerant?: boolean; coupure?: boolean } = {}) {
    localStorage.clear();
    const envois: { methode: string; url: string; corps: any }[] = [];
    let modeleTicket: any = null;
    const repondre = (r: HttpRequest<unknown>): unknown => {
      const url = r.url.replace(/^.*\/api\/pdv/, '').replace(/^.*\/api/, '');
      if (r.method !== 'GET') {
        envois.push({ methode: r.method, url, corps: r.body });
        if (url.startsWith('/devis') && !url.endsWith('/encaissement')) {
          return { ...devis, numero: r.method === 'POST' ? 'DV-NEUF' : devis.numero };
        }
        modeleTicket = { id: 50, numero: 'T-50', dateVente: '2026-12-28T10:00:00Z', lignes: [], totalBrut: 0, total: 1234, modePaiementLibelle: 'Especes', statut: 'VALIDEE' };
        return modeleTicket;
      }
      if (/hotel|chambre/.test(url)) { return { actif: false, sejours: [] }; }
      if (/\/pdf|facture/.test(url)) { return new Blob(['pdf']); }
      if (url === '/articles/caisse') { return [ciment, pose]; }
      if (url === '/categories') { return [{ id: 5, nom: 'Gros oeuvre', actif: true }]; }
      if (/^\/sessions|^\/caisses\/sessions|ouvertes/.test(url)) { return [{ id: 20, caisseId: 30, caisseNom: 'Caisse 1', numero: 'S-20', statut: 'OUVERTE', nombreVentes: 0, chiffreAffaires: 0 }]; }
      if (url === '/materiaux/reglages') { return { ...reglages, ...options.reglages }; }
      if (url === '/conditionnements') { return [tonne]; }
      if (url === '/clients') { return { content: [client] }; }
      if (url === '/clients/7') { return client; }
      if (url === '/devis') { return { content: [devis] }; }
      if (url === '/devis/3') { return devis; }
      if (url === '/commandes-en-ligne') { return [enLigne]; }
      if (url === '/lieux/etat') { return options.lieux ? lieux : { actif: false, lieux: [], mesLieux: [] }; }
      if (url === '/lieux/caisse/30') { return lieux.lieux[0]; }
      if (url === '/lieux/disponibilites') { return [{ articleId: 1, lieuId: 1, disponible: 3, stock: 3 }, { articleId: 1, lieuId: 2, disponible: 7, stock: 9 }]; }
      if (url === '/ventes') { return { content: [{ id: 50, numero: 'T-50', dateVente: '2026-12-28T10:00:00Z', total: 1234, statut: 'VALIDEE', modePaiementLibelle: 'Especes' }], totalElements: 1, number: 0, totalPages: 1, last: true }; }
      if (url === '/ventes/50') { return { id: 50, numero: 'T-50', dateVente: '2026-12-28T10:00:00Z', lignes: [], total: 1234 }; }
      if (/nombre$/.test(url)) { return { conflits: 0 }; }
      if (/societe|parametres/.test(url)) { return { formatDocuments: 'A5' }; }
      return [];
    };
    TestBed.configureTestingModule({
      imports: [Caisse],
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([(r) => {
          if (options.coupure && r.method === 'POST' && r.url.endsWith('/ventes')) {
            envois.push({ methode: 'COUPURE', url: '/ventes', corps: r.body });
            return throwError(() => new HttpErrorResponse({ status: 0 }));
          }
          return of(new HttpResponse({ status: 200, body: repondre(r) }));
        }])),
        { provide: AuthService, useValue: {
          estRestauration: () => false, estMateriaux: () => options.materiaux ?? true, estPoste: () => false, connecte: () => true,
          aRole: () => options.gerant ?? true, aModule: () => true, utilisateur: () => ({ id: 1, nomComplet: 'Kofi' }) } }
      ]
    });
    const demander = spyOn(TestBed.inject(OperationService), 'demander').and.resolveTo(true);
    spyOn(window, 'open').and.returnValue(null);
    const f = TestBed.createComponent(Caisse);
    const page = f.nativeElement as HTMLElement;
    // Pas de whenStable : les relectures periodiques de l'ecran (setInterval) le feraient attendre sans fin.
    const stable = async () => { for (let i = 0; i < 3; i++) { f.detectChanges(); await new Promise((r) => setTimeout(r)); } f.detectChanges(); };
    await stable();
    const bouton = (texte: string) => [...page.querySelectorAll('button')].find((b) =>
      (b.getAttribute('aria-label') ?? '') === texte || sansEspaces(b.textContent ?? '').startsWith(sansEspaces(texte)))!;
    const cliquer = async (texte: string) => {
      const b = bouton(texte);
      if (!b) { throw new Error(`Bouton absent : ${texte}`); }
      expect(b.disabled).withContext(texte).toBeFalse();
      b.click();
      await stable();
    };
    const champ = (selecteur: string) => page.querySelector<HTMLInputElement>(selecteur)!;
    const saisir = async (selecteur: string, valeur: string) => {
      champ(selecteur).value = valeur;
      champ(selecteur).dispatchEvent(new Event('input'));
      await stable();
    };
    const scanner = async (code: string) => {
      await saisir('input[type=search]', code);
      champ('input[type=search]').dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
      await stable();
    };
    const choisirClient = async () => {
      await saisir('input[name=rechercheClient]', 'Awa');
      await new Promise((r) => setTimeout(r, 270));
      await stable();
      await cliquer('AwaC7');
    };
    const payer = async () => {
      page.querySelector<HTMLFormElement>('form.encaissement')!.dispatchEvent(new Event('submit'));
      await stable();
    };
    const texte = () => sansEspaces(page.textContent ?? '');
    const vente = () => envois.find((e) => e.url === '/ventes')?.corps;
    return { f, page, envois, demander, bouton, cliquer, saisir, scanner, choisirClient, payer, texte, vente, stable };
  }

  it('encaisse une vente simple, avec quantite tapee et remises', async () => {
    const c = await ouvrir({ materiaux: false });
    await c.scanner('3*11111111');
    await c.scanner('Pose');
    await c.cliquer('Remise sur Ciment');
    await c.saisir('.saisie-remise input', '10');
    await c.cliquer('Remise en pourcentage');
    await c.saisir('.saisie-remise input', '10');
    expect(c.texte()).toContain(sansEspaces('Total a payer 3,200 F'));
    await c.cliquer('Encaisser');
    await c.saisir('#remise', '200');
    await c.payer();
    const { cleHorsLigne, ...corps } = c.vente();
    expect(cleHorsLigne).toBeTruthy();
    expect(corps).toEqual({
      lignes: [
        { articleId: 1, quantite: 3, remise: 300, conditionnementId: null, quantiteLivree: null, lieuId: null },
        { articleId: 2, quantite: 1, remise: 0, conditionnementId: null, quantiteLivree: null, lieuId: null }],
      remise: 200, modePaiement: 'ESPECES', montantRecu: 3000, referencePaiement: undefined, clientNom: undefined, sessionId: 20,
      commandeEnLigneId: null, clientId: null, credit: false, acompte: null, sejourId: null, depot: null, stockConfirme: false, remisesMasquees: false
    });
    expect(c.texte()).toContain(sansEspaces('Paiement enregistre'));
    expect(c.texte()).toContain(sansEspaces('7 en stock'));
    await c.cliquer('Client suivant');
    expect(c.texte()).toContain(sansEspaces('Total a payer 0 F'));
  });

  it('refuse de depasser le stock hors commerce general', async () => {
    const c = await ouvrir({ materiaux: false });
    await c.scanner('11*11111111');
    expect(c.texte()).toContain(sansEspaces('Stock insuffisant pour Ciment'));
  });

  it('envoie au panier un article scanne pendant la saisie d\'une remise', async () => {
    const c = await ouvrir({ materiaux: false });
    await c.scanner('11111111');
    await c.cliquer('Remise sur Ciment');
    const remise = c.page.querySelector('.saisie-remise input')!;
    for (const key of [...'22222222', 'Enter']) {
      remise.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true }));
    }
    await c.stable();
    expect(c.page.querySelector('.saisie-remise')).toBeNull();
    expect(c.texte()).toContain(sansEspaces('Total a payer 1,500 F'));
  });

  it('charge un devis et l\'encaisse a ses prix, sans le modifier', async () => {
    const c = await ouvrir();
    await c.cliquer('📄 Devis');
    await c.cliquer('Charger');
    expect(c.texte()).toContain(sansEspaces('📄 Devis DV-3 '));
    expect(c.texte()).toContain(sansEspaces('Total a payer 1,650 F'));
    await c.cliquer('Encaisser');
    expect(c.page.querySelector('#remise')).toBeNull();
    await c.payer();
    expect(c.envois).toEqual([{ methode: 'POST', url: '/devis/3/encaissement', corps: {
      modePaiement: 'ESPECES', montantRecu: 1650, referencePaiement: null, sessionId: 20, credit: false, acompte: null, depot: null,
      stockConfirme: false, remisesMasquees: false, emportes: null } }]);
    expect(c.texte()).toContain(sansEspaces('Paiement enregistre'));
  });

  it('met a jour le devis modifie avant de l\'encaisser', async () => {
    const c = await ouvrir();
    await c.cliquer('📄 Devis');
    await c.cliquer('Charger');
    await c.cliquer('Ajouter un Ciment');
    expect(c.texte()).toContain(sansEspaces('DV-3 (modifie)'));
    await c.cliquer('Encaisser');
    await c.payer();
    expect(c.envois.map((e) => e.methode + ' ' + e.url)).toEqual(['PUT /devis/3', 'POST /devis/3/encaissement']);
    expect(c.envois[0].corps).toEqual({ clientId: 7, clientNom: null, lignes: [{ articleId: 1, conditionnementId: null, quantite: 3, remise: 100 }],
      remise: 50, valableJusqu: '2026-12-31', note: 'urgent' });
  });

  it('enregistre le panier en devis puis le vide ; quitter un devis vide aussi le panier', async () => {
    const c = await ouvrir();
    await c.scanner('22222222');
    await c.cliquer('📄 Enregistrer en devis');
    expect(c.texte()).toContain(sansEspaces('Indiquez le client du devis'));
    await c.saisir('input[name=rechercheClient]', 'Mme Adjoa');
    await c.cliquer('📄 Enregistrer en devis');
    expect(c.envois).toEqual([{ methode: 'POST', url: '/devis', corps: { clientId: null, clientNom: 'Mme Adjoa',
      lignes: [{ articleId: 2, conditionnementId: null, quantite: 1, remise: 0 }], remise: 0, valableJusqu: null, note: null } }]);
    expect(c.texte()).toContain(sansEspaces('Devis DV-NEUF enregistre'));
    expect(c.texte()).toContain(sansEspaces('Total a payer 0 F'));
    await c.cliquer('📄 Devis');
    await c.cliquer('Charger');
    await c.cliquer('Quitter le devis');
    expect(c.texte()).not.toContain(sansEspaces('DV-3'));
    expect(c.texte()).toContain(sansEspaces('Total a payer 0 F'));
  });

  it('vend a credit avec l\'acompte minimum', async () => {
    const c = await ouvrir();
    await c.choisirClient();
    await c.scanner('2*11111111');
    await c.cliquer('Encaisser');
    await c.cliquer('A credit / acompte');
    await c.payer();
    expect(c.vente()).toEqual(jasmine.objectContaining({ clientId: 7, clientNom: 'Awa', credit: true, acompte: 400, montantRecu: 400, depot: null }));
    expect(c.demander).toHaveBeenCalled();
  });

  it('paie avec le compte du client, complete en especes', async () => {
    const c = await ouvrir();
    await c.choisirClient();
    await c.scanner('2*11111111');
    await c.cliquer('Encaisser');
    await c.cliquer('Compte client');
    await c.payer();
    expect(c.vente()).toEqual(jasmine.objectContaining({ depot: 1500, modePaiement: 'ESPECES', montantRecu: 500 }));
  });

  it('livre le reste plus tard', async () => {
    const c = await ouvrir();
    await c.choisirClient();
    await c.scanner('4*11111111');
    await c.cliquer('Encaisser');
    await c.cliquer('Reste a livrer');
    await c.saisir('.retrait-ligne input', '1');
    await c.payer();
    expect(c.vente().lignes[0]).toEqual(jasmine.objectContaining({ quantite: 4, quantiteLivree: 1, lieuId: null }));
  });

  it('fait confirmer une vente qui entame le stock reserve', async () => {
    const c = await ouvrir();
    await c.scanner('10*11111111');
    await c.cliquer('Ajouter un Ciment');
    expect(c.texte()).toContain(sansEspaces('vous touchez au stock reserve de Ciment'));
    await c.cliquer('Encaisser');
    expect(c.demander).toHaveBeenCalledWith(jasmine.objectContaining({ titre: 'Stock reserve ou insuffisant' }));
    await c.payer();
    expect(c.vente().stockConfirme).toBeTrue();
  });

  it('repartit une ligne entre les lieux, remise comprise', async () => {
    const c = await ouvrir({ lieux: true });
    await c.scanner('9*11111111');
    await c.cliquer('Remise sur Ciment');
    await c.saisir('.saisie-remise input', '900');
    await c.cliquer('Encaisser');
    await c.payer();
    expect(c.vente().lignes).toEqual([
      { articleId: 1, quantite: 3, remise: 300, conditionnementId: null, quantiteLivree: 3, lieuId: 1 },
      { articleId: 1, quantite: 6, remise: 600, conditionnementId: null, quantiteLivree: 0, lieuId: 2 }]);
  });

  it('signale une repartition incomplete et la corrige', async () => {
    const c = await ouvrir({ lieux: true });
    await c.scanner('9*11111111');
    await c.cliquer('Encaisser');
    await c.saisir('input[aria-label="Quantite de Ciment a ce lieu"]', '2');
    expect(c.texte()).toContain(sansEspaces('Ciment : il reste 1 a repartir.'));
    await c.cliquer('Retirer ce lieu pour Ciment');
    expect(c.texte()).toContain(sansEspaces('Depot n\'a pas assez de Ciment (7 disponible).'));
  });

  it('encaisse un devis en repartissant les lieux', async () => {
    const c = await ouvrir({ lieux: true });
    await c.cliquer('📄 Devis');
    await c.cliquer('Charger');
    await c.cliquer('Encaisser');
    await c.payer();
    expect(c.envois[0].corps.emportes).toEqual([{ articleId: 1, conditionnementId: null, quantite: 2, lieuId: 1, quantiteLieu: 2 }]);
  });

  it('propose les unites de vente et reconnait le code du conditionnement', async () => {
    const c = await ouvrir({ reglages: { conditionnementsActifs: true } });
    await c.scanner('2*99999999');
    expect(c.texte()).toContain(sansEspaces('Total a payer 7,200 F'));
    await c.scanner('Ciment');
    expect(c.texte()).toContain(sansEspaces('Choisissez l\'unite de vente'));
    await c.cliquer('sac Unite de base');
    await c.cliquer('Encaisser');
    await c.payer();
    expect(c.vente().lignes.map((l: any) => [l.conditionnementId, l.quantite])).toEqual([[9, 2], [null, 1]]);
  });

  it('garde la vente sur l\'appareil sans connexion, especes seulement', async () => {
    const c = await ouvrir({ materiaux: false });
    await c.scanner('2*11111111');
    const horsLigne = TestBed.inject(PdvHorsLigneService);
    horsLigne.enLigne.set(false);
    await c.stable();
    await c.cliquer('Encaisser');
    await c.payer();
    expect(c.vente()).toBeUndefined();
    expect(horsLigne.enAttente()[0]).toEqual(jasmine.objectContaining({ sessionId: 20, remise: 0, montantRecu: 2000, total: 2000,
      lignes: [{ articleId: 1, conditionnementId: null, quantite: 2, prixUnitaire: 1000, remise: 0, libelle: 'Ciment' }] }));
    expect(c.texte()).toContain(sansEspaces('gardee sur l\'appareil'));
  });

  it('garde la vente avec la meme cle si le reseau tombe pendant l\'encaissement', async () => {
    const c = await ouvrir({ materiaux: false, coupure: true });
    await c.scanner('22222222');
    await c.cliquer('Encaisser');
    await c.payer();
    expect(TestBed.inject(PdvHorsLigneService).enAttente()[0].cle).toBe(c.vente().cleHorsLigne);
  });

  it('refuse hors ligne une remise au-dela du plafond du caissier, et une vente sur compte client', async () => {
    const c = await ouvrir({ materiaux: true, gerant: false, coupure: true });
    await c.scanner('22222222');
    await c.cliquer('Encaisser');
    await c.saisir('#remise', '100');
    await c.payer();
    expect(c.texte()).toContain(sansEspaces('la remise du ticket depasse les 10 % accordes par un caissier'));
    await c.cliquer('Retour');
  });

  it('encaisse une commande en ligne deja payee', async () => {
    const c = await ouvrir({ materiaux: false });
    await c.cliquer('🌐 En ligne');
    await c.cliquer('Encaisser et remettre');
    await c.payer();
    expect(c.vente()).toEqual(jasmine.objectContaining({ commandeEnLigneId: 4, modePaiement: 'MOBILE_MONEY', montantRecu: null,
      referencePaiement: 'WEB-4', clientNom: 'Yao' }));
  });

  it('paie le panier avec l\'avoir d\'un retour valide', async () => {
    const c = await ouvrir();
    await c.cliquer('↩ Retour / echange');
    const relire = spyOn(TestBed.inject(PdvService), 'catalogueCaisse').and.callThrough();
    c.f.debugElement.query(By.directive(SaisieRetourPdv)).triggerEventHandler('enregistre',
      { id: 6, numero: 'RT-6', venteId: 50, clientId: 7, clientNom: 'Awa', montant: 1500, montantDeduit: 0, montantAvoir: 1500, statut: 'VALIDE' });
    await c.stable();
    expect(c.texte()).toContain(sansEspaces('↩ Retour RT-6'));
    // Ce qui est rendu se revend aussitot : le stock affiche est relu.
    expect(relire).toHaveBeenCalledTimes(1);
    await c.scanner('11111111');
    await c.cliquer('Encaisser');
    await c.payer();
    expect(c.vente()).toEqual(jasmine.objectContaining({ clientId: 7, modePaiement: 'COMPTE_CLIENT', depot: 1000, montantRecu: null }));
    expect(c.texte()).not.toContain(sansEspaces('RT-6'));
  });

  it('affiche le motif d\'un retour refuse', async () => {
    const c = await ouvrir();
    await c.cliquer('↩ Retour / echange');
    c.f.debugElement.query(By.directive(SaisieRetourPdv)).triggerEventHandler('enregistre',
      { id: 6, numero: 'RT-6', venteId: 50, clientId: 7, clientNom: 'Awa', montant: 1500, montantDeduit: 0, montantAvoir: 0, statut: 'REFUSE', motifRefus: 'Sac ouvert' });
    await c.stable();
    expect(c.texte()).toContain(sansEspaces('Refuse : Sac ouvert.'));
  });

  it('retrouve une commande encaissee et ses documents', async () => {
    const c = await ouvrir();
    await c.cliquer('🧾 Commandes');
    await c.cliquer('🧾 T-50');
    expect(c.bouton('🧾Ticket')).toBeTruthy();
    await c.cliquer('📄Facture');
    expect(window.open).toHaveBeenCalled();
  });
});
