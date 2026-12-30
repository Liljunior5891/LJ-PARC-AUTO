import { Injectable, inject } from '@angular/core';
import { AuthService } from '../../../core/auth/auth.service';
import { Ticket } from '../../../core/models/pdv';
import { OptionsPdvService } from '../../../core/services/options-pdv.service';
import { PdvHorsLigneService, VenteHorsLigne } from '../../../core/services/pdv-hors-ligne.service';
import { SessionTravailService } from '../../../core/services/session-travail.service';
import { imprimerBonsCuisine } from '../../../shared/bon-cuisine';
import { francs } from '../../../shared/montant';
import { ClientCaisse } from './client-caisse';
import { CommandesEnLigneCaisse } from './commandes-en-ligne-caisse';
import { DevisCaisse } from './devis-caisse';
import { LieuxCaisse } from './lieux-caisse';
import { cle, montantDe, prix, remiseDe } from './ligne-panier';
import { LivraisonCaisse } from './livraison-caisse';
import { PaiementCaisse } from './paiement-caisse';
import { PanierCaisse } from './panier-caisse';
import { remiseAuDelaDuPlafond } from './remise-ligne';

/** Vente sans connexion : gardee sur l'appareil, elle partira au retour du reseau. */
@Injectable()
export class VenteHorsLigneCaisse {
  private readonly auth = inject(AuthService);
  private readonly horsLigne = inject(PdvHorsLigneService);
  private readonly options = inject(OptionsPdvService);
  private readonly session = inject(SessionTravailService).courante;
  private readonly panier = inject(PanierCaisse);
  private readonly client = inject(ClientCaisse);
  private readonly paiement = inject(PaiementCaisse);
  private readonly devis = inject(DevisCaisse);
  private readonly enLigne = inject(CommandesEnLigneCaisse);
  private readonly livraison = inject(LivraisonCaisse);
  private readonly lieux = inject(LieuxCaisse);

  /**
   * Hors ligne, seule une vente simple au comptoir est possible : en especes,
   * sans compte client ni credit, sans devis, commande en ligne ou reste a livrer.
   * Renvoie la raison du refus, ou null si la vente peut etre gardee.
   */
  refus(): string | null {
    if (!this.session()) {
      return 'aucune session de caisse ouverte sur cet appareil';
    }
    if (this.paiement.mode() !== 'ESPECES' || this.paiement.parCompte()) {
      return 'hors ligne, seules les especes sont acceptees';
    }
    if (this.paiement.credit() || this.client.fiche()) {
      return 'la vente sur compte client attend le retour du reseau';
    }
    if (this.devis.charge() || this.enLigne.chargee()) {
      return 'un devis ou une commande en ligne s\'encaisse avec le reseau';
    }
    if (this.livraison.resteALivrer() || (this.lieux.choix() && !this.lieux.toutAuMagasin())) {
      return 'une livraison en plusieurs fois ou depuis un autre lieu attend le retour du reseau';
    }
    // Le serveur refuserait la vente a la synchronisation, une fois le client parti.
    const plafond = this.options.reglages()?.remiseMaxCaissierPourcent ?? 10;
    const depasse = this.auth.aRole('ADMIN', 'GERANT') ? null : remiseAuDelaDuPlafond(this.panier.lignes().map((l) => ({
      cle: cle(l), nom: l.article.nom, montant: montantDe(l), remise: remiseDe(l)
    })), francs(this.panier.remise() || 0), plafond);
    if (depasse) {
      return `${depasse} depasse les ${plafond} % accordes par un caissier, faites encaisser par le gerant`;
    }
    return null;
  }

  /** Garde la vente sur l'appareil ; rend son ticket provisoire et ce qu'il faut dire au caissier. */
  garder(cleVente: string): { ticket: Ticket; message: string } {
    const session = this.session();
    const maintenant = new Date().toISOString();
    const numero = this.horsLigne.numeroProvisoire();
    const vendeur = this.auth.utilisateur()?.nomComplet ?? '';
    const lignes = this.panier.lignes().map((l) => ({
      articleId: l.article.id,
      conditionnementId: l.conditionnement?.id ?? null,
      quantite: l.quantite,
      prixUnitaire: prix(l),
      remise: remiseDe(l),
      libelle: l.conditionnement ? `${l.article.nom} (${l.conditionnement.nom})` : l.article.nom
    }));
    const vente: VenteHorsLigne = {
      cle: cleVente,
      numeroProvisoire: numero,
      saisieLe: maintenant,
      sessionId: session?.id ?? null,
      lignes,
      remise: francs(this.panier.remise() || 0),
      montantRecu: this.paiement.montantRecu(),
      clientNom: this.client.nom.trim() || null,
      total: this.panier.total()
    };
    const garde = this.horsLigne.mettreEnFile(vente);
    const ticket: Ticket = {
      id: 0,
      numero,
      dateVente: maintenant,
      caissierNom: vendeur,
      clientNom: vente.clientNom ?? undefined,
      sessionNumero: session?.numero ?? '',
      lignes: lignes.map((l) => ({ articleId: l.articleId, libelle: l.libelle, prixUnitaire: l.prixUnitaire,
        quantite: l.quantite, remise: l.remise, total: francs(l.prixUnitaire * l.quantite) - l.remise, conditionnementId: l.conditionnementId })),
      totalBrut: this.panier.totalBrut(),
      remise: vente.remise,
      total: this.panier.total(),
      modePaiement: 'ESPECES',
      modePaiementLibelle: 'Especes',
      montantRecu: this.paiement.montantRecu() ?? this.panier.total(),
      monnaieRendue: this.paiement.monnaie(),
      statut: 'VALIDEE'
    };
    if (this.auth.estRestauration()) {
      // Les ecrans de cuisine ne recoivent rien sans reseau : le bon s'imprime depuis cet appareil.
      imprimerBonsCuisine([{
        poste: 'Cuisine et bar', type: 'BON', repere: 'Comptoir', numero, date: maintenant, caissier: vendeur,
        lignes: lignes.map((l) => ({ quantite: l.quantite, libelle: l.libelle })), note: 'Commande prise hors ligne',
        largeurPapier: 80, copies: 1
      }]);
    }
    return {
      ticket,
      message: garde
        ? `Vente ${numero} gardee sur l'appareil : elle sera enregistree au retour du reseau.`
        : `Vente ${numero} gardee seulement tant que cette page reste ouverte (stockage de l'appareil plein) : `
          + 'ne fermez pas la caisse avant le retour du reseau.'
    };
  }
}
