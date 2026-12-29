import { NO_ERRORS_SCHEMA, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { Subject } from 'rxjs';
import { VerrouService } from '../core/services/verrou.service';
import { lisible, ouvrirPage } from '../testing/page-essai';
import { Shell } from './shell';

/** Le cadre de l'application : menu selon le profil, compte, verrou, caisse affectee. Les composants poses dedans sont ignores. */
describe('Shell', () => {
  let detruire: () => void;
  afterEach(() => detruire());

  async function ouvrir(o: { roles: string[]; modules?: string[]; variantes?: Record<string, string>; poste?: boolean; superAdmin?: boolean; compte?: object; caisses?: () => unknown[]; petit?: boolean; options?: object }) {
    TestBed.overrideComponent(Shell, { set: { imports: [RouterOutlet, RouterLink, RouterLinkActive], schemas: [NO_ERRORS_SCHEMA] } });
    spyOn(window, 'matchMedia').and.returnValue({ matches: !!o.petit } as MediaQueryList);
    const modules = o.modules ?? [];
    const logout = jasmine.createSpy('logout');
    const utilisateur = { id: 1, nomComplet: 'Kofi Mensah', email: 'k@b.tg', roles: o.roles, modules, entrepriseId: 1, entrepriseNom: 'Baobab', ...o.compte };
    const e = await ouvrirPage(Shell, {
      roles: o.roles, modules,
      auth: { estPoste: () => !!o.poste, estSuperAdmin: () => !!o.superAdmin, estMateriaux: () => o.variantes?.['POINT_DE_VENTE'] === 'MATERIAUX', assistance: signal(null), utilisateur: () => utilisateur,
        peutUtiliser: (m: string) => modules.includes(m), variante: (m: string) => o.variantes?.[m] ?? null, pageAccueil: () => '/accueil', rafraichirProfil: () => undefined, logout },
      repondre: (u) => u.endsWith('/caisses/disponibles') ? (o.caisses?.() ?? [{ id: 1 }]) : u.endsWith('/lieux/etat') ? { actif: false } : u.endsWith('/reglages') ? (o.options ?? {}) : { nom: 'Le Baobab' }
    });
    detruire = () => e.f.destroy();
    const routeur = TestBed.inject(Router);
    const allerA = spyOn(routeur, 'navigateByUrl').and.resolveTo(true);
    const surPage = async (url: string) => { (routeur.events as Subject<unknown>).next(new NavigationEnd(1, url, url)); await e.stable(); };
    const textes = (s: string) => [...e.page.querySelectorAll(s)].map((x) => lisible(x.textContent).replace(/^» ?| ▾$/g, ''));
    return { ...e, logout, allerA, surPage, onglets: () => textes('.onglet'), entrees: () => textes('.panneau .entree'), sous: () => textes('.sous-entree'), courant: () => textes('.onglet.actif') };
  }

  it('montre a l\'administrateur les onglets de ses modules et suit la page ouverte', async () => {
    const e = await ouvrir({ roles: ['ADMIN'], modules: ['POINT_DE_VENTE', 'HOTEL'], variantes: { POINT_DE_VENTE: 'RESTAURATION' } });
    expect(e.onglets()).toEqual(['Point de vente', 'Hôtel', 'Administration']);
    await e.surPage('/pdv/articles?q=riz');
    expect(e.entrees()).toEqual(['Tableau de bord', 'Ventes', 'Stock', 'Achats et depenses', 'Caisse', 'Tresorerie', 'Rapports', 'Reglages']);
    expect(e.sous()).toEqual(['Produits', 'Categories', 'Options des plats', 'Inventaire']);
    await e.surPage('/hotel/menage');
    expect(e.courant()).toEqual(['Hôtel']);
    expect(e.texte()).toContain('Le Baobab');
  });

  it('cache ce que le profil et les options n\'ouvrent pas', async () => {
    const e = await ouvrir({ roles: ['GERANT'], modules: ['POINT_DE_VENTE'], variantes: { POINT_DE_VENTE: 'MATERIAUX' } });
    await e.surPage('/pdv/lieux');
    expect(e.onglets()).toEqual(['Point de vente']);
    expect(e.entrees()).toEqual(['Tableau de bord', 'Ventes', 'Clients', 'Stock', 'Achats et depenses', 'Caisse', 'Rapports']);
    expect(e.sous()).toEqual(['Produits', 'Categories', 'Inventaire', 'Magasins et entrepots']);
  });

  it('ouvre, replie et deplie les onglets et les groupes', async () => {
    const e = await ouvrir({ roles: ['ADMIN'], modules: ['POINT_DE_VENTE', 'HOTEL'], variantes: { POINT_DE_VENTE: 'BOUTIQUE' } });
    await e.surPage('/hotel/menage');
    await e.cliquer('Point de vente');
    expect(e.courant()).toEqual(['Point de vente']);
    expect(e.page.querySelector('.onglet.courant')?.textContent).toContain('Hôtel');
    await e.cliquer('»Stock');
    expect(e.allerA).toHaveBeenCalledOnceWith('/pdv/articles');
    expect(e.sous()).toContain('Inventaire');
    await e.cliquer('Point de vente');
    expect(e.entrees()).toEqual([]);
    await e.cliquer('Deplier le menu');
    expect(e.entrees()).toContain('Stock');
  });

  it('se replie apres chaque page sur un petit ecran', async () => {
    const e = await ouvrir({ roles: ['ADMIN'], modules: ['HOTEL'], petit: true });
    expect(e.entrees()).toEqual([]);
    await e.cliquer('Deplier le menu');
    expect(e.entrees()).toContain('Planning');
    await e.surPage('/hotel/planning');
    expect(e.entrees()).toEqual([]);
  });

  it('ouvre le menu du compte, le referme au clic ailleurs et deconnecte', async () => {
    const e = await ouvrir({ roles: ['ADMIN'], modules: ['PAIE'] });
    const compte = async () => { e.page.querySelector<HTMLElement>('.profil')!.click(); await e.stable(); };
    expect(e.page.querySelector('.avatar')?.textContent).toBe('KM');
    await compte();
    expect(e.page.querySelector('.menu-compte')).not.toBeNull();
    document.body.click();
    await e.stable();
    expect(e.page.querySelector('.menu-compte')).toBeNull();
    await compte();
    await e.cliquer('Mes bulletins de paie');
    await compte();
    await e.cliquer('Guide');
    expect(e.naviguer.calls.allArgs()).toEqual([[['/mes-bulletins']], [['/guide']]]);
    await compte();
    await e.cliquer('Mon compte', e.page.querySelector('.menu-compte')!);
    expect(e.page.querySelector('app-panneau-compte')).not.toBeNull();
    await compte();
    await e.cliquer('Deconnexion');
    expect(e.logout).toHaveBeenCalled();
    expect(TestBed.inject(VerrouService).verrouille()).toBeTrue();
  });

  it('ouvre « Mon compte » tant que le mot de passe est provisoire', async () => {
    const e = await ouvrir({ roles: ['ADMIN'], compte: { motDePasseAChanger: true } });
    expect(e.page.querySelector('app-panneau-compte')).not.toBeNull();
  });

  it('fait attendre le caissier sans caisse, puis lui ouvre son ecran', async () => {
    let caisses: unknown[] = [];
    const e = await ouvrir({ roles: ['CAISSIER'], modules: ['POINT_DE_VENTE'], poste: true, caisses: () => caisses });
    expect(e.page.querySelector('.barre-poste')).not.toBeNull();
    expect(e.onglets()).toEqual([]);
    const attente = () => e.page.querySelector('app-sans-caisse');
    expect(e.page.querySelector('router-outlet')).toBeNull();
    caisses = [{ id: 1 }];
    attente()!.dispatchEvent(new Event('reverifier'));
    await e.stable();
    expect(attente()).toBeNull();
    expect(e.page.querySelector('router-outlet')).not.toBeNull();
    expect(e.page.querySelector('app-verrou-caisse')).not.toBeNull();
    await e.surPage('/pdv/salle');
    expect(e.page.querySelector('.marque-poste small')?.textContent).toBe('Plan de salle');
  });

  for (const [nom, o] of [
    ['du point de vente', { roles: ['SERVEUR'], modules: ['POINT_DE_VENTE'], poste: true, options: { minutesVerrouCaisse: 7 } }],
    ['des agences', { roles: ['CAISSIER_AGENCE'], modules: ['AGENCES'], options: { minutesVerrouCaisse: 7 } }]
  ] as const) {
    it(`verrouille sans geste apres le delai ${nom}`, async () => {
      const e = await ouvrir({ ...o, roles: [...o.roles], modules: [...o.modules] });
      const verrou = TestBed.inject(VerrouService);
      expect(verrou.minutes()).toBe(7);
      verrou.verrouille.set(false);
      verrou.minutes.set(0.001);
      await e.stable();
      await new Promise((r) => setTimeout(r, 150));
      await e.stable();
      expect(e.page.querySelector('app-verrou-caisse')).not.toBeNull();
    });
  }

  it('passe en barre fine sur la caisse et revient au grand menu', async () => {
    const e = await ouvrir({ roles: ['ADMIN'], modules: ['POINT_DE_VENTE'], variantes: { POINT_DE_VENTE: 'BOUTIQUE' } });
    await e.surPage('/pdv/caisse');
    expect(e.page.querySelector('.barre-poste')).not.toBeNull();
    expect(e.page.querySelector('.caisse-sombre')).not.toBeNull();
    await e.cliquer('Afficher le menu');
    expect(e.page.querySelector('.barre-haute')).not.toBeNull();
  });

  it('donne au super-administrateur sa seule console', async () => {
    const e = await ouvrir({ roles: ['SUPER_ADMIN'], superAdmin: true });
    expect(e.onglets()).toEqual(['Tableau de bord', 'Entreprises', 'Abonnements', 'Marketplace', "Journal d'audit", 'Maintenance', 'Parametrage']);
    expect(e.lectures.filter((u) => u.includes('societe') || u.includes('caisses'))).toEqual([]);
  });
});
