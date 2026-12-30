import { Injectable, computed, inject, signal } from '@angular/core';
import { switchMap } from 'rxjs';
import { Devis } from '../../../core/models/materiaux';
import { Ticket } from '../../../core/models/pdv';
import { MESSAGE_ANNULATION } from '../../../core/operation/operation.interceptor';
import { OperationService } from '../../../core/operation/operation.service';
import { erreurReseau } from '../../../core/services/agences-hors-ligne.service';
import { MateriauxService } from '../../../core/services/materiaux.service';
import { PdvHorsLigneService } from '../../../core/services/pdv-hors-ligne.service';
import { PdvService } from '../../../core/services/pdv.service';
import { SessionTravailService } from '../../../core/services/session-travail.service';
import { francs, montantsDesParts } from '../../../shared/montant';
import { NoteDeChambreCaisse } from '../../../shared/note-de-chambre';
import { AvisCaisse } from './avis-caisse';
import { ClientCaisse } from './client-caisse';
import { CommandesEnLigneCaisse } from './commandes-en-ligne-caisse';
import { DevisCaisse } from './devis-caisse';
import { LieuxCaisse } from './lieux-caisse';
import { LignePanier, prix, remiseDe } from './ligne-panier';
import { LivraisonCaisse } from './livraison-caisse';
import { PaiementCaisse } from './paiement-caisse';
import { PanierCaisse } from './panier-caisse';
import { ReglagesCaisse } from './reglages-caisse';
import { repartirRemise } from './remise-ligne';
import { StockCaisse } from './stock-caisse';
import { VenteHorsLigneCaisse } from './vente-hors-ligne-caisse';

/** Envoi de la vente : au serveur, sur son devis, ou gardee sur l'appareil sans reseau. */
@Injectable()
export class EncaissementCaisse {
  private readonly service = inject(PdvService);
  private readonly materiauxService = inject(MateriauxService);
  private readonly horsLigne = inject(PdvHorsLigneService);
  private readonly operation = inject(OperationService);
  private readonly session = inject(SessionTravailService).courante;
  private readonly chambre = inject(NoteDeChambreCaisse);
  private readonly panier = inject(PanierCaisse);
  private readonly client = inject(ClientCaisse);
  private readonly paiement = inject(PaiementCaisse);
  private readonly devis = inject(DevisCaisse);
  private readonly enLigne = inject(CommandesEnLigneCaisse);
  private readonly stock = inject(StockCaisse);
  private readonly livraison = inject(LivraisonCaisse);
  private readonly lieux = inject(LieuxCaisse);
  private readonly reglages = inject(ReglagesCaisse);
  private readonly venteHorsLigne = inject(VenteHorsLigneCaisse);
  private readonly avis = inject(AvisCaisse);

  readonly enCours = signal(false);

  /** Le panier, le paiement et la remise de la marchandise sont complets. */
  readonly possible = computed(() => {
    if (this.panier.lignes().length === 0 || !this.paiement.suffisant()) {
      return false;
    }
    if (this.lieux.choix()) {
      if (this.lieux.probleme() !== null) {
        return false;
      }
    } else if (this.livraison.resteALivrer() && (!this.client.fiche() || !this.livraison.valide())) {
      return false;
    }
    return this.paiement.modeEnvoye() !== 'CHAMBRE'
      || (!!this.chambre.sejourId() && !this.paiement.credit() && !this.paiement.parCompte() && !this.devis.charge());
  });

  envoyer(terminer: (ticket: Ticket) => void): void {
    this.enCours.set(true);
    this.avis.erreur.set(null);
    const fini = (ticket: Ticket) => {
      this.enCours.set(false);
      terminer(ticket);
    };
    const devis = this.devis.charge();
    if (devis) {
      this.envoyerDevis(devis, fini);
    } else {
      this.envoyerVente(fini);
    }
  }

  private envoyerVente(fini: (ticket: Ticket) => void): void {
    // Une seule cle pour la vente : si la reponse se perd, sa copie hors ligne la reprend
    // et le serveur reconnait la vente deja enregistree au lieu d'en creer une seconde.
    const cle = this.horsLigne.nouvelleCle();
    const garder = () => {
      const { ticket, message } = this.venteHorsLigne.garder(cle);
      fini(ticket);
      this.avis.information.set(message);
    };
    // Deja sans connexion : la vente est gardee sur l'appareil sans attendre le delai du reseau.
    if (!this.horsLigne.enLigne() && this.venteHorsLigne.refus() === null) {
      garder();
      return;
    }
    const mode = this.paiement.modeEnvoye();
    this.service
      .encaisser({
        // Une ligne repartie entre plusieurs lieux part en autant de lignes, chacune avec son lieu.
        lignes: this.panier.lignes().flatMap((l) => this.parLieu(l).map((p, i, parts) => ({
          articleId: l.article.id,
          quantite: p.quantite,
          remise: repartirRemise(remiseDe(l), montantsDesParts(prix(l), parts.map((x) => x.quantite)))[i],
          conditionnementId: l.conditionnement?.id ?? null,
          quantiteLivree: p.quantiteLivree,
          lieuId: p.lieuId
        }))),
        remise: francs(this.panier.remise() || 0),
        modePaiement: mode,
        montantRecu: mode === 'ESPECES' ? this.paiement.montantRecu() : null,
        referencePaiement: this.paiement.reference || undefined,
        clientNom: this.client.nom.trim() || undefined,
        sessionId: this.session()?.id,
        commandeEnLigneId: this.enLigne.chargee()?.id ?? null,
        clientId: this.client.fiche()?.id ?? null,
        credit: this.paiement.credit(),
        acompte: this.paiement.credit() ? this.paiement.acompte() ?? 0 : null,
        cleHorsLigne: cle,
        sejourId: mode === 'CHAMBRE' ? this.chambre.sejourId() : null,
        depot: this.paiement.depotUtilise() || null,
        stockConfirme: this.stock.confirme(),
        remisesMasquees: this.reglages.materiaux && this.reglages.remisesMasquees()
      })
      .subscribe({
        next: (ticket) => {
          this.chambre.sejourId.set(null);
          fini(ticket);
        },
        error: (e) => {
          // Coupure du reseau (ou maintenance) pendant l'encaissement : la vente est gardee sur l'appareil.
          const coupure = erreurReseau(e) && e?.error?.message !== MESSAGE_ANNULATION;
          if (coupure) {
            this.horsLigne.signalerCoupure();
          }
          if (coupure && this.venteHorsLigne.refus() === null) {
            this.operation.imposerSucces('Vente gardee sur l\'appareil : elle partira au retour du reseau');
            garder();
            return;
          }
          this.echec(coupure
            ? `Pas de connexion : ${this.venteHorsLigne.refus()}`
            : this.avis.message(e, 'Encaissement impossible.'));
        }
      });
  }

  /** Devis charge : enregistre d'abord les modifications du panier, puis l'encaisse a ses prix. */
  private envoyerDevis(devis: Devis, fini: (ticket: Ticket) => void): void {
    let siEchec = 'Mise a jour du devis impossible.';
    this.devis.mettreAJour(devis).pipe(switchMap((maj) => {
      siEchec = 'Encaissement du devis impossible.';
      return this.encaisserDevis(maj.id);
    })).subscribe({
      next: fini,
      error: (e) => this.echec(this.avis.message(e, siEchec))
    });
  }

  private encaisserDevis(id: number) {
    const mode = this.paiement.modeEnvoye();
    return this.materiauxService.encaisserDevis(id, {
      modePaiement: mode,
      montantRecu: mode === 'ESPECES' ? this.paiement.montantRecu() : null,
      referencePaiement: this.paiement.reference || null,
      sessionId: this.session()?.id,
      credit: this.paiement.credit(),
      acompte: this.paiement.credit() ? this.paiement.acompte() ?? 0 : null,
      depot: this.paiement.depotUtilise() || null,
      stockConfirme: this.stock.confirme(),
      remisesMasquees: this.reglages.remisesMasquees(),
      emportes: this.livraison.resteALivrer() || this.lieux.choix()
        ? this.panier.lignes().flatMap((l) => {
            if (!l.article.suiviStock) {
              return [{ articleId: l.article.id, conditionnementId: l.conditionnement?.id ?? null, quantite: l.quantite,
                lieuId: null, quantiteLieu: null }];
            }
            // Une part par lieu : la ligne du devis est decoupee de la meme facon.
            return this.parLieu(l).map((p) => ({
              articleId: l.article.id,
              conditionnementId: l.conditionnement?.id ?? null,
              quantite: p.quantiteLivree ?? 0,
              lieuId: p.lieuId,
              quantiteLieu: p.lieuId === null ? null : p.quantite
            }));
          })
        : null
    });
  }

  /** Lignes envoyees au serveur : une par part, chacune avec son lieu et ce qui est emporte. */
  private parLieu(l: LignePanier): { quantite: number; quantiteLivree: number | null; lieuId: number | null }[] {
    if (!(this.lieux.choix() && l.article.suiviStock)) {
      const emporte = this.livraison.resteALivrer() && l.article.suiviStock ? this.livraison.emporte(l) : null;
      return [{ quantite: l.quantite, quantiteLivree: emporte, lieuId: null }];
    }
    return this.lieux.partsDe(l).map((p, i) => ({ quantite: this.lieux.quantitePart(l, i), quantiteLivree: p.emporte ?? 0, lieuId: p.lieuId }));
  }

  private echec(message: string): void {
    this.enCours.set(false);
    this.avis.erreur.set(message);
  }
}
