import { Injectable, computed, inject, signal } from '@angular/core';
import { AuthService } from '../../../core/auth/auth.service';
import { ModePaiementPdv } from '../../../core/models/pdv';
import { francs } from '../../../shared/montant';
import { ClientCaisse } from './client-caisse';
import { CommandesEnLigneCaisse } from './commandes-en-ligne-caisse';
import { PanierCaisse } from './panier-caisse';
import { ReglagesCaisse } from './reglages-caisse';

/** Billets proposes en raccourci pour le montant recu en especes. */
const BILLETS = [500, 1000, 2000, 5000, 10000];

/** Comment le client paie : moyen, credit, compte client, montant recu et monnaie. */
@Injectable()
export class PaiementCaisse {
  private readonly panier = inject(PanierCaisse);
  private readonly client = inject(ClientCaisse);
  private readonly reglages = inject(ReglagesCaisse);
  private readonly enLigne = inject(CommandesEnLigneCaisse);
  private readonly estGestionnaire = inject(AuthService).aRole('ADMIN', 'GERANT');

  readonly mode = signal<ModePaiementPdv>('ESPECES');
  readonly montantRecu = signal<number | null>(null);
  reference = '';
  readonly credit = signal(false);
  readonly acompte = signal<number | null>(0);
  /** Moyen « Compte client » choisi : l'argent depose par le client paie l'achat. */
  readonly parCompte = signal(false);

  /** Credit propose a l'encaissement : active par l'administrateur, et permis a ce profil. */
  readonly creditPossible = computed(() => {
    const r = this.reglages.valeurs();
    return this.reglages.materiaux && !!r?.creditActif && (r.creditCaissier || this.estGestionnaire) && !this.enLigne.chargee();
  });
  /** Du maintenant : le total, ou l'acompte d'une vente a credit. */
  readonly duMaintenant = computed(() => (this.credit() ? Math.min(francs(this.acompte() ?? 0), this.panier.total()) : this.panier.total()));
  /** Part prise sur le compte du client : tout ce qui est du, dans la limite de son solde. */
  readonly depotUtilise = computed(() =>
    this.parCompte() && this.client.soldeDepot() > 0 ? Math.min(Math.floor(this.client.soldeDepot()), this.duMaintenant()) : 0);
  /** Paye maintenant par le moyen choisi : ce qui est du, moins la part prise sur le depot. */
  readonly aPayer = computed(() => Math.max(0, this.duMaintenant() - this.depotUtilise()));
  /** Le compte du client paie tout : aucun autre moyen n'est demande. */
  readonly compteSuffit = computed(() => this.parCompte() && this.depotUtilise() > 0 && this.aPayer() === 0);
  /** Moyen envoye au serveur : « Compte client » s'il paie tout, sinon celui du reste. */
  readonly modeEnvoye = computed<ModePaiementPdv>(() => (this.compteSuffit() ? 'COMPTE_CLIENT' : this.mode()));
  readonly monnaie = computed(() => Math.max(0, (this.montantRecu() ?? 0) - this.aPayer()));
  /** Part de la somme due deja recue, pour la jauge de la fenetre d'encaissement. */
  readonly progression = computed(() =>
    this.aPayer() <= 0 ? 100 : Math.min(100, Math.round(((this.montantRecu() ?? 0) / this.aPayer()) * 100)));
  readonly billets = computed(() => {
    const total = this.aPayer();
    const suggestions = new Set<number>([total, Math.ceil(total / 1000) * 1000]);
    BILLETS.filter((b) => b > total).forEach((b) => suggestions.add(b));
    return [...suggestions].filter((v) => v >= total).sort((a, b) => a - b).slice(0, 5);
  });
  /** L'acompte est valable et, en especes, le client a donne assez. */
  readonly suffisant = computed(() => {
    if (this.credit() && (!this.client.fiche() || (this.acompte() ?? 0) < 0 || (this.acompte() ?? 0) >= this.panier.total())) {
      return false;
    }
    return this.mode() !== 'ESPECES' || (this.montantRecu() ?? 0) >= this.aPayer();
  });

  /** Nouvel encaissement : au comptant, le montant exact ; l'avoir d'un echange paie d'abord le panier. */
  commencer(mode: ModePaiementPdv, avecAvoir: boolean, reference: string): void {
    this.mode.set(mode);
    this.credit.set(false);
    this.acompte.set(0);
    this.parCompte.set(avecAvoir);
    this.recevoirLeCompte();
    this.reference = reference;
  }

  /** Sans credit ni compte client : la vente est finie, ou son client retire. */
  auComptant(): void {
    this.credit.set(false);
    this.parCompte.set(false);
  }

  /** Le montant recu suit ce qui est a payer maintenant. */
  recevoirLeCompte(): void {
    this.montantRecu.set(this.aPayer());
  }

  basculerCredit(credit: boolean): void {
    this.credit.set(credit);
    if (credit) {
      this.acompte.set(Math.ceil((this.panier.total() * (this.reglages.valeurs()?.acompteMinimum ?? 0)) / 100));
    }
    this.recevoirLeCompte();
  }

  changerAcompte(valeur: number | null): void {
    this.acompte.set(valeur);
    this.recevoirLeCompte();
  }

  /** Choisit ou quitte le moyen « Compte client ». */
  basculerCompte(): void {
    if (this.client.soldeDepot() <= 0) {
      return;
    }
    this.parCompte.update((v) => !v);
    this.recevoirLeCompte();
  }
}
