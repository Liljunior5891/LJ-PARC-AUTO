import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { ModePaiementPdv, Ticket } from '../../../core/models/pdv';
import { LigneCommande } from '../../../core/models/restauration';
import { AffichageCaisseService } from '../../../core/services/affichage-caisse.service';
import { RestaurationService } from '../../../core/services/restauration.service';
import { SessionTravailService } from '../../../core/services/session-travail.service';
import { SocieteService } from '../../../core/services/societe.service';
import { francs } from '../../../shared/montant';
import { NoteDeChambreCaisse } from '../../../shared/note-de-chambre';
import { imprimerTicket } from '../../../shared/ticket-pdv';
import { CommandeOuverte } from './commande-ouverte';

const BILLETS = [500, 1000, 2000, 5000, 10000];

export const MODES_PAR_TOUCHE: Record<string, ModePaiementPdv> = { F6: 'ESPECES', F7: 'MOBILE_MONEY', F8: 'CARTE' };

/** Le reglement de la commande, en une fois ou par convive, puis son ticket. */
@Injectable()
export class ReglementCommande {
  private readonly service = inject(RestaurationService);
  private readonly societeService = inject(SocieteService);
  private readonly router = inject(Router);
  readonly chambre = inject(NoteDeChambreCaisse);
  /** Impression automatique du recu, reglee par poste comme a la caisse boutique. */
  readonly affichage = inject(AffichageCaisseService);
  // Session ouverte par un gerant sur laquelle le poste encaisse : indefinie tant qu'elle n'est pas lue, nulle si aucune
  private readonly sessions = inject(SessionTravailService);
  private readonly courante = inject(CommandeOuverte);

  readonly modes = this.chambre.modes;

  // Encaissement
  readonly paiement = signal(false);

  readonly parConvive = signal(false);

  /** Quantite reglee par ligne, en partage par convive. */
  readonly parts = signal<Record<number, number>>({});

  readonly mode = signal<ModePaiementPdv>('ESPECES');
  readonly montantRecu = signal<number | null>(null);
  readonly remise = signal(0);
  reference = '';
  readonly dernierTicket = signal<Ticket | null>(null);

  readonly montantAPayer = computed(() => {
    const base = this.parConvive()
      ? this.courante.aPayer().reduce((s, l) => s + francs((this.parts()[l.id] ?? 0) * l.prixUnitaire), 0)
      : this.courante.commande()?.resume.resteAPayer ?? 0;
    return Math.max(0, base - francs(this.remise() || 0));
  });

  readonly monnaie = computed(() => Math.max(0, (this.montantRecu() ?? 0) - this.montantAPayer()));

  readonly billets = computed(() => {
    const total = this.montantAPayer();
    const suggestions = new Set<number>([total, Math.ceil(total / 1000) * 1000]);
    BILLETS.filter((b) => b > total).forEach((b) => suggestions.add(b));
    return [...suggestions].filter((v) => v >= total).sort((a, b) => a - b).slice(0, 5);
  });

  /** Part de la somme due deja recue, pour la jauge de la fenetre d'encaissement. */
  readonly progression = computed(() =>
    this.montantAPayer() <= 0 ? 100 : Math.min(100, Math.round(((this.montantRecu() ?? 0) / this.montantAPayer()) * 100)));

  readonly paiementPossible = computed(
    () =>
      this.montantAPayer() > 0 &&
      (this.mode() !== 'ESPECES' || (this.montantRecu() ?? 0) >= this.montantAPayer()) &&
      (this.mode() !== 'CHAMBRE' || !!this.chambre.sejourId())
  );

  /** La commande se regle une fois preparee et entierement servie. */
  ouvrirPaiement(mode: ModePaiementPdv = 'ESPECES'): void {
    if (this.courante.enAttente().length > 0) {
      this.courante.erreur.set(this.courante.peutEnvoyer
        ? "Envoyez d'abord les articles en preparation : ils devront etre servis avant l'encaissement."
        : "Transmettez d'abord les articles a la caisse : ils devront etre prepares et servis avant l'encaissement.");
      return;
    }
    if (this.courante.proposees().length > 0) {
      this.courante.erreur.set('Des articles attendent la validation de la caisse : ils devront etre prepares et servis avant l\'encaissement.');
      return;
    }
    if (this.courante.nonServies().length > 0) {
      this.courante.erreur.set(`${this.courante.nonServies().length} article(s) pas encore servi(s) : la commande doit etre preparee et servie avant l'encaissement.`);
      return;
    }
    this.afficherPaiement(mode);
  }

  private afficherPaiement(mode: ModePaiementPdv): void {
    this.parConvive.set(false);
    this.parts.set({});
    this.remise.set(0);
    this.mode.set(mode === 'ESPECES' && this.chambre.reconnaitre(this.courante.commande()?.resume.repere) ? 'CHAMBRE' : mode);
    this.reference = '';
    this.courante.erreur.set(null);
    this.montantRecu.set(this.courante.commande()?.resume.resteAPayer ?? 0);
    this.paiement.set(true);
  }

  /** Touche affichee sur la tuile d'un moyen de paiement. */
  toucheDuMode(mode: ModePaiementPdv): string | null {
    return Object.keys(MODES_PAR_TOUCHE).find((t) => MODES_PAR_TOUCHE[t] === mode) ?? null;
  }

  choisirMode(mode: ModePaiementPdv): void {
    if (mode === 'CHAMBRE') {
      this.chambre.charger();
    }
    this.mode.set(mode);
  }

  basculerConvive(actif: boolean): void {
    this.parConvive.set(actif);
    this.parts.set({});
    this.montantRecu.set(this.montantAPayer());
  }

  changerPart(ligne: LigneCommande, delta: number): void {
    const actuelle = this.parts()[ligne.id] ?? 0;
    const suivante = Math.min(ligne.quantite, Math.max(0, actuelle + delta));
    this.parts.update((p) => ({ ...p, [ligne.id]: suivante }));
    this.montantRecu.set(this.montantAPayer());
  }

  async encaisser(): Promise<void> {
    if (this.courante.occupe() || !this.paiementPossible()) {
      return;
    }
    const lignes = this.parConvive()
      ? Object.entries(this.parts())
          .filter(([, q]) => q > 0)
          .map(([ligneId, quantite]) => ({ ligneId: Number(ligneId), quantite }))
      : undefined;
    this.courante.occupe.set(true);
    this.courante.erreur.set(null);
    this.service
      .encaisser(this.courante.id, {
        lignes,
        remise: this.remise() || 0,
        modePaiement: this.mode(),
        montantRecu: this.mode() === 'ESPECES' ? this.montantRecu() : null,
        referencePaiement: this.reference || undefined,
        sessionId: this.courante.session()?.id,
        sejourId: this.mode() === 'CHAMBRE' ? this.chambre.sejourId() : null
      })
      .subscribe({
        next: (resultat) => {
          this.chambre.sejourId.set(null);
          this.courante.occupe.set(false);
          this.paiement.set(false);
          this.courante.commande.set(resultat.commande);
          this.dernierTicket.set(resultat.ticket);
          this.sessions.rafraichir();
          if (this.affichage.impressionAuto()) {
            this.imprimerTicket(resultat.ticket);
          }
        },
        error: (e) => {
          this.courante.occupe.set(false);
          this.courante.erreur.set(this.courante.message(e, 'Encaissement impossible.'));
        }
      });
  }

  imprimerTicket(ticket: Ticket): void {
    this.societeService.lire().subscribe({
      next: (societe) => imprimerTicket(ticket, societe),
      error: () => imprimerTicket(ticket, null)
    });
  }

  fermerTicket(): void {
    this.dernierTicket.set(null);
    if (!this.courante.ouverte()) {
      // Vente au comptoir reglee : la caisse est prete pour le client suivant.
      void this.router.navigateByUrl(this.courante.commande()?.resume.tableId ? '/pdv/salle' : '/pdv/comptoir');
    }
  }
}
