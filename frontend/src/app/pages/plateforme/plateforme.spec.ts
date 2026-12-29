import { signal } from '@angular/core';
import { EtatPlateformeService } from '../../core/services/etat-plateforme.service';
import { ouvrirPage } from '../../testing/page-essai';
import { FetesPlateforme } from './fetes-plateforme';
import { NotificationsPlateforme } from './notifications-plateforme';
import { ParametresPlateformeComponent } from './parametres-plateforme';
import { ReversementsPlateforme } from './reversements-plateforme';
import { UtilisateursPlateforme } from './utilisateurs-plateforme';
import { WhatsAppPlateforme } from './whatsapp-plateforme';

/** Les ecrans du super-administrateur : ce que chacun lit et ce qu'il envoie. */
describe('Ecrans de la plateforme', () => {
  it('fetes : regle une fete et met le decor a jour', async () => {
    const actualiser = jasmine.createSpy();
    const fete = { code: 'NOEL', libelle: 'Noel', lunaire: false, active: true, decalage: 0, debut: '2026-12-20', fin: '2026-12-26', enCours: true };
    const e = await ouvrirPage(FetesPlateforme, { repondre: () => [fete], providers: [{ provide: EtatPlateformeService, useValue: { actualiser, apercuFete: signal(null), fete: signal(null) } }] });
    e.f.componentInstance.regler(fete as never, false, 1);
    await e.stable();
    expect(e.lectures).toEqual(['/plateforme/fetes']);
    expect(e.partis()).toEqual([['PUT /plateforme/fetes/NOEL', { active: false, decalage: 1 }]]);
    expect(actualiser).toHaveBeenCalled();
  });

  it('notifications : filtre et renvoie', async () => {
    const e = await ouvrirPage(NotificationsPlateforme, { repondre: (u) => u.endsWith('/etat') ? { emailBranche: true, smsBranche: false, whatsappBranche: false } : [] });
    const p = e.f.componentInstance;
    p.canal = 'EMAIL'; p.statut = 'ECHEC';
    p.charger();
    p.renvoyer({ id: 5 } as never, new Event('click'));
    await e.stable();
    expect(e.lectures).toEqual(['/plateforme/notifications/etat', '/plateforme/notifications', '/plateforme/notifications?canal=EMAIL&statut=ECHEC']);
    expect(e.partis()).toEqual([['POST /plateforme/notifications/5/renvoi', null]]);
  });

  it('parametres : confirmation de l\'inscription', async () => {
    const e = await ouvrirPage(ParametresPlateformeComponent, { repondre: () => ({ inscriptionConfirmationEmail: true, serveurEmailConfigure: true }) });
    e.f.componentInstance.basculer(true);
    await e.stable();
    expect(e.lectures).toEqual(['/plateforme/parametres']);
    expect(e.partis()).toEqual([['PUT /plateforme/parametres', { inscriptionConfirmationEmail: true }]]);
    expect(e.texte()).toContain('Confirmation par e-mail activee.');
  });

  it('reversements : commission, paiement, refus et remboursements', async () => {
    const e = await ouvrirPage(ReversementsPlateforme, { repondre: () => ({ tauxCommission: 5, demandes: [], soldes: [], historique: [], aRembourser: [], paiementsARembourser: [] }) });
    const p = e.f.componentInstance;
    const faire = async (a: object, texte: string) => { p.ouvrir(a as never); p.texte = texte; p.valider(a as never); await e.stable(); };
    p.enregistrerTaux();
    await e.stable();
    await faire({ type: 'payer', reversement: { id: 1 } }, ' V1 ');
    await faire({ type: 'refuser', reversement: { id: 2 } }, 'Non');
    await faire({ type: 'rembourser', commande: { id: 3 } }, 'V3');
    await faire({ type: 'rembourserPaiement', paiement: { reference: 'P4' } }, 'V4');
    const base = '/plateforme/reversements';
    expect(e.lectures).toEqual([base]);
    expect(e.partis()).toEqual([[`PUT ${base}/commission`, { taux: 5 }], [`POST ${base}/1/payer`, { reference: 'V1' }], [`POST ${base}/2/refuser`, { motif: 'Non' }],
      [`POST ${base}/remboursements/3`, { reference: 'V3' }], [`POST ${base}/paiements/P4/rembourser`, { reference: 'V4' }]]);
    p.ouvrir({ type: 'refuser', reversement: { id: 2 } } as never);
    p.valider(p.action()!);
    expect(p.erreur()).toBe('Indiquez le motif.');
  });

  it('utilisateurs : recherche, fiche, mot de passe et actions', async () => {
    const compte = { id: 9, email: 'a@b.tg', nom: 'Awa', nomComplet: 'Awa K', actif: true, roles: [], rolesLibelles: [], entrepriseId: 2, entrepriseNom: 'E', entrepriseStatut: 'ACTIVE', motDePasseAChanger: false, deuxFacteurs: true };
    const e = await ouvrirPage(UtilisateursPlateforme, { repondre: (u) => u.endsWith('/mot-de-passe') ? { motDePasse: 'provisoire' } : u.startsWith('/plateforme/utilisateurs')
      ? { content: [compte], totalElements: 1, totalPages: 1, number: 0, size: 50 } : [] });
    const p = e.f.componentInstance;
    p.recherche = ' awa '; p.filtreEntreprise = 2; p.filtreActif = 'true';
    p.filtrer();
    await e.stable();
    const base = '/plateforme/utilisateurs';
    expect(e.lectures.filter((u) => u.startsWith(base))).toEqual([`${base}?page=0&taille=50`, `${base}?page=0&taille=50&q=awa&entrepriseId=2&actif=true`]);
    p.ouvrirEdition(compte);
    p.enregistrerFiche();
    await e.stable();
    p.ouvrirMotDePasse(compte);
    p.reinitialiser();
    await e.stable();
    expect(p.provisoire()).toBe('provisoire');
    for (const a of ['desactiver', 'activer', 'deconnecter', 'deux-facteurs'] as const) { p.demander(compte, a); p.confirmer(); await e.stable(); }
    expect(e.partis()).toEqual([[`PUT ${base}/9`, { email: 'a@b.tg', nom: 'Awa', prenom: '', telephone: '' }], [`PUT ${base}/9/mot-de-passe`, { motDePasse: '' }],
      [`PATCH ${base}/9/activation`, { actif: false }], [`PATCH ${base}/9/activation`, { actif: true }], [`POST ${base}/9/deconnexion`, {}], [`DELETE ${base}/9/deux-facteurs`, null]]);
  });

  it('WhatsApp : reglage, code QR, liaison et essai', async () => {
    const reglage = { actif: true, url: 'http://waha', cleDefinie: true, session: 'nova', pauseMs: 100 };
    const e = await ouvrirPage(WhatsAppPlateforme, { repondre: (u) => u.endsWith('/qr') ? { mimetype: 'image/png', data: 'QQ==' } : u.endsWith('/session') ? { statut: 'SCAN_QR_CODE' } : reglage });
    const p = e.f.componentInstance;
    const base = '/plateforme/whatsapp';
    expect(e.lectures).toEqual([base, `${base}/session`, `${base}/session/qr`]);
    expect(p.qr()).toBe('data:image/png;base64,QQ==');
    p.enregistrer();
    await e.stable();
    p.telephone = ' 90000000 ';
    p.demarrer(); await e.stable();
    p.deconnecter(); await e.stable();
    p.essayer(); await e.stable();
    expect(e.partis()).toEqual([[`PUT ${base}`, { ...reglage, cleApi: '' }], [`POST ${base}/session/demarrer`, null], [`POST ${base}/session/deconnecter`, null], [`POST ${base}/essai`, { telephone: '90000000' }]]);
    e.f.destroy();
  });
});
