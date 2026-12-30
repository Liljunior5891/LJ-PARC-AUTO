import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, ElementRef, OnInit, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { AuthService } from '../../../core/auth/auth.service';
import { CommandeEnLigne } from '../../../core/models/marketplace';
import { ClientPdv, Devis } from '../../../core/models/materiaux';
import { ModePaiementPdv, Ticket } from '../../../core/models/pdv';
import { OperationService } from '../../../core/operation/operation.service';
import { AffichageCaisseService } from '../../../core/services/affichage-caisse.service';
import { LieuxService } from '../../../core/services/lieux.service';
import { MateriauxService } from '../../../core/services/materiaux.service';
import { PdvHorsLigneService } from '../../../core/services/pdv-hors-ligne.service';
import { SessionTravailService } from '../../../core/services/session-travail.service';
import { BandeauSession } from '../../../shared/bandeau-session';
import { BoutonEspeces } from '../../../shared/bouton-especes';
import { ChoixSejour } from '../../../shared/choix-sejour';
import { CompteClientPdv } from '../../../shared/compte-client-pdv';
import { FormulaireClientPdv } from '../../../shared/formulaire-client-pdv';
import { Modale } from '../../../shared/modale';
import { NoteDeChambreCaisse } from '../../../shared/note-de-chambre';
import { SaisieNombre } from '../../../shared/saisie-nombre';
import { SaisieRetourPdv } from '../../../shared/saisie-retour-pdv';
import { SuiteListe } from '../../../shared/suite-liste';
import { BoutonRemise } from '../../../shared/tresorerie-pdv';
import { AjoutCaisse } from './ajout-caisse';
import { AvisCaisse } from './avis-caisse';
import { CatalogueCaisse } from './catalogue-caisse';
import { ClientCaisse } from './client-caisse';
import { CommandesEnLigneCaisse } from './commandes-en-ligne-caisse';
import { CommandesEncaissees } from './commandes-encaissees';
import { DevisCaisse } from './devis-caisse';
import { EncaissementCaisse } from './encaissement-caisse';
import { ImpressionCaisse } from './impression-caisse';
import { LieuxCaisse } from './lieux-caisse';
import { depuisBase, enBase, libelleUnite, montantDe, prix, remiseDe, uniteBase } from './ligne-panier';
import { LivraisonCaisse } from './livraison-caisse';
import { PaiementCaisse } from './paiement-caisse';
import { PanierCaisse } from './panier-caisse';
import { ReglagesCaisse } from './reglages-caisse';
import { RetourCaisse } from './retour-caisse';
import { SaisieCaisse } from './saisie-caisse';
import { SaisieRemiseCaisse } from './saisie-remise-caisse';
import { StockCaisse } from './stock-caisse';
import { VenteHorsLigneCaisse } from './vente-hors-ligne-caisse';

/** Touches qui choisissent le moyen de paiement (et ouvrent l'encaissement depuis la caisse). */
const MODES_PAR_TOUCHE: Record<string, ModePaiementPdv> = { F6: 'ESPECES', F7: 'MOBILE_MONEY', F8: 'CARTE' };

/**
 * Caisse de la boutique, au meme format que celle du restaurant mais sans
 * table ni cuisine : les produits en photo a gauche, la commande du client a
 * droite, l'encaissement en une fenetre.
 * <p>
 * L'ecran n'enchaine que les etapes de la vente et le clavier ; chaque sujet (panier, stock,
 * client, devis, lieux, paiement...) a sa classe dans ce dossier, creee avec l'ecran.
 * <p>
 * La recherche garde le focus pour la douchette (Entree valide le code lu).
 * Le panier reste dans le navigateur jusqu'a l'encaissement ; les prix
 * affiches viennent du catalogue, le serveur recalcule tout et fait foi.
 */
@Component({
  selector: 'app-caisse',
  imports: [SaisieNombre, FormsModule, DecimalPipe, DatePipe, Modale, BandeauSession, BoutonEspeces, BoutonRemise, CompteClientPdv, FormulaireClientPdv, SuiteListe, SaisieRetourPdv, ChoixSejour],
  providers: [NoteDeChambreCaisse, AjoutCaisse, AvisCaisse, CatalogueCaisse, ClientCaisse, CommandesEnLigneCaisse, CommandesEncaissees,
    DevisCaisse, EncaissementCaisse, ImpressionCaisse, LieuxCaisse, LivraisonCaisse, PaiementCaisse, PanierCaisse, ReglagesCaisse,
    RetourCaisse, SaisieCaisse, SaisieRemiseCaisse, StockCaisse, VenteHorsLigneCaisse],
  templateUrl: './caisse.html',
  styleUrls: ['../commande/commande.scss', './caisse.scss'],
  host: { '(document:keydown)': 'captureDouchette($event)', '[class.sombre]': 'affichage.sombre()' }
})
export class Caisse implements OnInit {
  private readonly auth = inject(AuthService);
  private readonly materiauxService = inject(MateriauxService);
  private readonly lieuxService = inject(LieuxService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);
  /** Confirmation des operations importantes (encaissement, stock reserve). */
  private readonly operation = inject(OperationService);
  /** Session ouverte par un gerant sur laquelle le poste encaisse : indefinie tant qu'elle n'est pas lue, nulle si aucune. */
  private readonly sessions = inject(SessionTravailService);
  readonly session = this.sessions.courante;
  /** Vente sans connexion : copies du catalogue et file des ventes a envoyer. */
  readonly horsLigne = inject(PdvHorsLigneService);
  /** Theme sombre et menu replie, retenus sur ce poste. */
  readonly affichage = inject(AffichageCaisseService);
  readonly chambre = inject(NoteDeChambreCaisse);

  readonly ajout = inject(AjoutCaisse);
  readonly avis = inject(AvisCaisse);
  readonly catalogue = inject(CatalogueCaisse);
  readonly client = inject(ClientCaisse);
  readonly devis = inject(DevisCaisse);
  readonly encaissees = inject(CommandesEncaissees);
  readonly encaissement = inject(EncaissementCaisse);
  readonly enLigne = inject(CommandesEnLigneCaisse);
  readonly impression = inject(ImpressionCaisse);
  readonly lieux = inject(LieuxCaisse);
  readonly livraison = inject(LivraisonCaisse);
  readonly paiement = inject(PaiementCaisse);
  readonly panier = inject(PanierCaisse);
  readonly reglages = inject(ReglagesCaisse);
  readonly retour = inject(RetourCaisse);
  readonly saisieRemise = inject(SaisieRemiseCaisse);
  readonly saisie = inject(SaisieCaisse);
  readonly stock = inject(StockCaisse);

  readonly estGestionnaire = this.auth.aRole('ADMIN', 'GERANT');
  readonly vendeur = this.auth.utilisateur()?.nomComplet ?? '';
  /** Un poste de caisse a toujours la barre fine : le bouton « mode caisse » ne sert qu'aux autres. */
  readonly estPoste = this.auth.estPoste();
  readonly marketplace = this.auth.aModule('MARKETPLACE');

  /** Sur telephone, une seule vue a la fois : les produits ou la commande. */
  readonly vueMobile = signal<'carte' | 'commande'>('carte');
  readonly fenetrePaiement = signal(false);
  readonly dernierTicket = signal<Ticket | null>(null);
  /** Fiche client ouverte en creation depuis le comptoir. */
  readonly nouveauClient = signal(false);
  /** Compte client ouvert (versements). */
  readonly compteOuvert = signal<{ id: number; versement: boolean } | null>(null);

  private readonly champRecherche = viewChild<ElementRef<HTMLInputElement>>('champRecherche');
  private readonly champRecu = viewChild<ElementRef<HTMLInputElement>>('champRecu');
  private readonly boutonClientSuivant = viewChild<ElementRef<HTMLButtonElement>>('clientSuivant');

  // Calculs d'une ligne, pour la page
  readonly prixLigne = prix;
  readonly remiseLigne = remiseDe;
  readonly montantLigne = montantDe;
  readonly libelleUnite = libelleUnite;
  readonly uniteBase = uniteBase;
  readonly enBase = enBase;
  readonly depuisBase = depuisBase;

  initialesClient(nom: string): string {
    return (nom || '?').split(/\s+/).filter(Boolean).slice(0, 2).map((m) => m[0].toUpperCase()).join('');
  }

  /** Nombre entier de conditionnements que couvre le stock disponible. */
  disponiblesEn(stock: number, coefficient: number): number {
    return coefficient > 0 ? Math.floor(stock / coefficient) : 0;
  }

  ngOnInit(): void {
    const parametres = this.route.snapshot.queryParamMap;
    this.avis.focusDemande.subscribe(() => this.refocaliser());
    this.ajout.debut.subscribe(() => this.fermerVenteTerminee());
    this.horsLigne.demarrer();
    this.chambre.charger(() => {
      this.client.nom = this.chambre.nomDemande(parametres.get('sejour')) ?? this.client.nom;
    });
    this.impression.lireFormat();
    this.catalogue.charger();
    this.refocaliser();
    if (this.marketplace) {
      this.enLigne.suivre();
      // Ouverte depuis la notification d'une nouvelle commande en ligne.
      if (parametres.has('enLigne')) {
        this.enLigne.fenetre.set(true);
      }
    }
    if (this.reglages.materiaux) {
      this.initialiserMateriaux();
    }
  }

  private initialiserMateriaux(): void {
    this.lieuxService.chargerEtat();
    this.materiauxService.reglages().subscribe({
      next: (r) => {
        this.reglages.valeurs.set(r);
        if (r.conditionnementsActifs) {
          this.catalogue.chargerConditionnements();
        }
      }
    });
    const parametres = this.route.snapshot.queryParamMap;
    const devisId = Number(parametres.get('devis'));
    if (devisId) {
      this.devis.chargerParId(devisId, () => this.vueMobile.set('commande'));
    } else if (parametres.has('nouveauDevis')) {
      this.avis.signaler('Composez le panier, choisissez le client, puis « Enregistrer en devis ».');
    }
  }

  // ------------------------------------------------------ preparer la vente

  viderPanier(): void {
    this.enLigne.chargee.set(null);
    this.devis.quitter();
    this.refocaliser();
  }

  choisirClient(client: ClientPdv): void {
    this.client.choisir(client);
    this.panier.modifie.set(true);
    this.refocaliser();
  }

  retirerClient(): void {
    this.client.oublier();
    this.paiement.auComptant();
    this.panier.modifie.set(true);
  }

  clientCree(client: ClientPdv): void {
    this.nouveauClient.set(false);
    this.choisirClient(client);
  }

  chargerDevis(devis: Devis): void {
    this.devis.charger(devis, () => this.vueMobile.set('commande'));
  }

  /** Quitte le devis charge sans le modifier. */
  quitterDevis(): void {
    this.viderPanier();
    this.router.navigate([], { queryParams: {} });
  }

  /** Remise au client : la commande en ligne passe dans le panier, puis s'encaisse comme une vente. */
  encaisserEnLigne(commande: CommandeEnLigne): void {
    if (!this.enLigne.charger(commande)) {
      return;
    }
    this.vueMobile.set('commande');
    // Deja payee en ligne : le reglement est du mobile money, reference de la commande.
    if (commande.statutPaiement === 'PAYEE') {
      void this.ouvrirPaiement('MOBILE_MONEY', commande.numero);
    } else {
      void this.ouvrirPaiement();
    }
  }

  // -------------------------------------------------------- encaissement

  async ouvrirPaiement(mode: ModePaiementPdv = 'ESPECES', reference = ''): Promise<void> {
    if (this.panier.lignes().length === 0) {
      return;
    }
    const refusee = this.panier.lignes().find((l) => this.panier.remiseRefusee(l));
    if (refusee) {
      this.avis.signaler(`La remise sur ${refusee.article.nom} depasse son prix : corrigez-la avant d'encaisser.`);
      return;
    }
    if (!(await this.confirmerStock())) {
      return;
    }
    if (!this.session()) {
      // Pas de vente sans session : seul un gerant l'ouvre.
      this.avis.signaler(this.sessions.choixRequis()
        ? 'Choisissez d\'abord la caisse sur laquelle vous encaissez.'
        : 'Caisse fermee : un gerant doit ouvrir la session avant toute vente.');
      return;
    }
    if (this.reglages.materiaux && this.reglages.valeurs()?.clientObligatoire && !this.client.fiche()) {
      this.avis.signaler('Choisissez d\'abord le client : chaque vente doit etre rattachee a une fiche client.');
      return;
    }
    if (!this.horsLigne.enLigne()) {
      // Sans connexion, seules les especes peuvent etre gardees sur l'appareil.
      mode = 'ESPECES';
    } else if (mode === 'ESPECES' && this.chambre.reconnaitre(this.client.nom)) {
      mode = 'CHAMBRE';
    }
    this.paiement.commencer(mode, this.retour.avoirAppliquable(), reference);
    this.livraison.basculer(false);
    if (this.lieux.choix()) {
      this.livraison.resteALivrer.set(true);
      this.lieux.preparer();
    } else if (this.stock.surVente()) {
      if (!this.client.fiche()) {
        this.avis.signaler('Le panier depasse le stock disponible : choisissez la fiche du client, le surplus lui sera livre a l\'arrivage.');
        return;
      }
      this.livraison.basculer(true);
    }
    this.avis.erreur.set(null);
    this.fenetrePaiement.set(true);
    this.selectionnerRecu();
  }

  /** Stock reserve ou insuffisant : le caissier confirme avant d'encaisser. */
  private async confirmerStock(): Promise<boolean> {
    this.stock.confirme.set(false);
    const alertes = this.stock.alertes();
    if (!alertes.length) {
      return true;
    }
    const accepte = await this.operation.demander({
      titre: 'Stock reserve ou insuffisant',
      message: alertes.join(' — ') + ' Continuer la vente ?',
      libelleAction: 'Oui, continuer la vente',
      danger: true
    });
    this.stock.confirme.set(accepte);
    return accepte;
  }

  /** Touche affichee sur la tuile d'un moyen de paiement. */
  toucheDuMode(mode: ModePaiementPdv): string | null {
    return Object.keys(MODES_PAR_TOUCHE).find((t) => MODES_PAR_TOUCHE[t] === mode) ?? null;
  }

  choisirMode(mode: ModePaiementPdv): void {
    if (mode === 'CHAMBRE') {
      this.chambre.charger();
    }
    this.paiement.mode.set(mode);
    this.selectionnerRecu();
  }

  async encaisser(): Promise<void> {
    if (this.encaissement.enCours() || !this.encaissement.possible()) {
      return;
    }
    const montant = (n: number) => `${Math.round(n).toLocaleString('fr-FR')} F`;
    const credit = this.paiement.credit();
    const demande = {
      titre: `Encaisser ${montant(this.paiement.aPayer())} ?`,
      message: credit
        ? `Vente a credit de ${montant(this.panier.total())} : ${montant(this.panier.total() - this.paiement.duMaintenant())} restent dus par le client.`
        : 'Verifiez le panier et le moyen de paiement : la vente sera enregistree et le stock mis a jour.',
      libelleAction: 'Encaisser'
    };
    // Devis modifie : sa mise a jour part juste avant l'encaissement, sans seconde confirmation.
    const devisAMettreAJour = !!this.devis.charge() && this.panier.modifie();
    // Au comptant, la fenetre d'encaissement est deja la verification : pas de seconde question.
    // Une vente a credit (de l'argent reste du) ou un devis a mettre a jour la gardent.
    if (devisAMettreAJour || credit) {
      const accepte = await (devisAMettreAJour ? this.operation.confirmer(demande) : this.operation.demander(demande));
      if (!accepte) {
        return;
      }
    }
    if (!this.encaissement.enCours()) {
      this.encaissement.envoyer((ticket) => this.venteTerminee(ticket));
    }
  }

  /** La vente est enregistree : ses documents se proposent et la caisse est prete pour le client suivant. */
  private venteTerminee(ticket: Ticket): void {
    this.fenetrePaiement.set(false);
    this.dernierTicket.set(ticket);
    if (this.affichage.impressionAuto()) {
      this.impression.recu(ticket);
    }
    // Entree passe au client suivant ; scanner un produit aussi.
    setTimeout(() => this.boutonClientSuivant()?.nativeElement.focus(), 50);
    this.lieux.lireBons(ticket.id);
    this.catalogue.decompter(this.panier.lignes());
    this.enLigne.terminer();
    this.devis.quitter();
    this.paiement.auComptant();
    this.retour.echange.set(null);
    this.livraison.resteALivrer.set(false);
    this.vueMobile.set('carte');
    this.sessions.rafraichir();
  }

  /** Premier produit du client suivant : l'ecran de la vente precedente se ferme seul. */
  private fermerVenteTerminee(): void {
    if (this.dernierTicket()) {
      this.dernierTicket.set(null);
      this.avis.information.set(null);
    }
  }

  nouvelleVente(): void {
    this.fermerVenteTerminee();
    this.refocaliser();
  }

  // ------------------------------------------------------ clavier et curseur

  captureDouchette(e: KeyboardEvent): void {
    const fenetreOuverte = this.fenetrePaiement() || this.enLigne.fenetre() || !!this.ajout.choixUnite() || this.devis.fenetre()
      || this.nouveauClient() || !!this.compteOuvert();
    if (!fenetreOuverte && !this.encaissees.fenetre() && !this.retour.fenetre() && this.raccourci(e)) {
      return;
    }
    // Fenetre d'encaissement : F9 valide, comme le bouton ; F6, F7, F8 changent le moyen de paiement.
    if (this.fenetrePaiement() && e.key === 'F9') {
      e.preventDefault();
      void this.encaisser();
      return;
    }
    const modeTouche = MODES_PAR_TOUCHE[e.key];
    if (this.fenetrePaiement() && modeTouche) {
      e.preventDefault();
      if (!this.paiement.compteSuffit() && (this.horsLigne.enLigne() || modeTouche === 'ESPECES')) {
        this.choisirMode(modeTouche);
      }
      return;
    }
    // Vente terminee : F9 ou Echap passent au client suivant.
    if (this.dernierTicket() && (e.key === 'F9' || e.key === 'Escape')) {
      e.preventDefault();
      this.nouvelleVente();
      return;
    }
    this.saisie.touche(e, !fenetreOuverte);
  }

  /** F2 : recherche ; F9 : encaisser ; Echap : vider la recherche. Vrai si la touche est prise. */
  private raccourci(e: KeyboardEvent): boolean {
    if (e.key === 'F2') {
      e.preventDefault();
      this.champRecherche()?.nativeElement.focus();
      return true;
    }
    if (e.key === 'F9' || MODES_PAR_TOUCHE[e.key]) {
      e.preventDefault();
      if (this.session() && this.panier.lignes().length > 0) {
        void this.ouvrirPaiement(MODES_PAR_TOUCHE[e.key] ?? 'ESPECES');
      }
      return true;
    }
    if (e.key === 'Escape' && this.catalogue.recherche()) {
      this.saisie.saisir('');
      return true;
    }
    return false;
  }

  private refocaliser(): void {
    // Sur telephone, le clavier ne doit pas surgir a chaque produit touche.
    if (this.grandEcran()) {
      setTimeout(() => this.champRecherche()?.nativeElement.focus());
    }
  }

  /** Le montant recu est pret a etre retape ; sur telephone, le clavier ne surgit pas tout seul. */
  private selectionnerRecu(): void {
    if (this.grandEcran()) {
      setTimeout(() => this.champRecu()?.nativeElement.select());
    }
  }

  private grandEcran(): boolean {
    return window.matchMedia('(min-width: 821px)').matches;
  }
}
