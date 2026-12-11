import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, OnDestroy, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import {
  AbonnementVue,
  MOYENS_PAIEMENT,
  MoyenPaiementAbonnement,
  OffreAbonnement,
  PaiementAbonnement,
  Periodicite,
  RESEAUX_PAYGATE,
  ReseauPayGate,
  TEINTES_ETATS
} from '../../core/models/abonnement';
import { CodeModule } from '../../core/models/models';
import { PRESENTATION_MODULES } from '../../core/models/plateforme';
import { AuthService } from '../../core/auth/auth.service';
import { AbonnementService } from '../../core/services/abonnement.service';
import { environment } from '../../../environments/environment';
import { imprimerFactureAbonnement } from '../../shared/facture-abonnement';
import { ouvrirFichier } from '../../shared/ouvrir-fichier';
import { ChoixFormule } from '../plateforme/choix-formule';
import { PieceJointe } from '../../shared/piece-jointe';
import { Modale } from '../../shared/modale';

const LIBELLES_MODULES: Record<string, string> = {
  GESTION_PARC: 'Gestion de parc',
  POINT_DE_VENTE: 'Point de vente',
  MARKETPLACE: 'Marketplace',
  AGENCES: 'Agences multiservices',
  PRESENCE: 'Gestion de presence'
};

function message(reponse: unknown, defaut: string): string {
  return (reponse as { error?: { message?: string } })?.error?.message ?? defaut;
}

/**
 * Abonnement de l'entreprise, pour son administrateur : etat et echeance,
 * consommation des limites, choix de la formule et des modules, declaration
 * du paiement avec sa preuve, historique et factures.
 */
@Component({
  selector: 'app-mon-abonnement',
  imports: [DatePipe, DecimalPipe, FormsModule, ChoixFormule, Modale, PieceJointe],
  templateUrl: './mon-abonnement.html',
  styleUrl: './mon-abonnement.scss'
})
export class MonAbonnement implements OnInit, OnDestroy {
  private readonly service = inject(AbonnementService);
  private readonly auth = inject(AuthService);

  readonly teintes = TEINTES_ETATS;
  /** La declaration manuelle ne propose pas le paiement en ligne : il a son propre bouton. */
  readonly moyens = MOYENS_PAIEMENT.filter((m) => m.code !== 'PAYGATE');
  readonly reseaux = RESEAUX_PAYGATE;
  readonly presentation = PRESENTATION_MODULES;
  readonly libellesModules = LIBELLES_MODULES;

  readonly abonnement = signal<AbonnementVue | null>(null);
  readonly offre = signal<OffreAbonnement | null>(null);
  readonly paiements = signal<PaiementAbonnement[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly enCours = signal(false);
  readonly choix = signal(false);

  readonly formuleId = signal<number | null>(null);
  readonly periodicite = signal<Periodicite>('MENSUEL');
  readonly modules = signal<CodeModule[]>([]);
  moyen: MoyenPaiementAbonnement = 'MOBILE_MONEY';
  reference = '';
  note = '';
  preuve: File | null = null;

  /** Paiement en ligne (PayGate) ou declaration d'un paiement fait autrement. */
  readonly mode = signal<'en-ligne' | 'declaration'>('declaration');
  reseau: ReseauPayGate = 'TMONEY';
  telephone = '';
  /** Paiement en ligne envoye, en attente de validation sur le telephone. */
  readonly attente = signal<PaiementAbonnement | null>(null);
  /** Paiement en ligne suivi dans la fenetre, jusqu'a sa validation sur le telephone. */
  readonly suivi = signal<{ p: PaiementAbonnement; reseau: ReseauPayGate; etat: 'ATTENTE' | 'VALIDE' | 'REJETE'; message?: string } | null>(null);
  readonly ecoule = signal(0);
  private debutAttente = 0;
  private minuteur?: ReturnType<typeof setInterval>;
  private finAttente = 0;

  ngOnInit(): void {
    this.charger();
  }

  ngOnDestroy(): void {
    this.arreterSuivi();
  }

  charger(): void {
    this.service.abonnement().subscribe({
      next: (a) => this.abonnement.set(a),
      error: (r) => this.erreur.set(message(r, 'Abonnement indisponible.'))
    });
    this.service.offre().subscribe({ next: (o) => this.offre.set(o) });
    this.service.paiements().subscribe({ next: (p) => this.paiements.set(p) });
    this.service.etat().subscribe();
  }

  /** Part de la periode deja ecoulee, pour la barre de l'echeance. */
  /** Instant fige a l'ouverture : recalcule a chaque rendu, la jauge changeait entre deux verifications d'Angular (NG0100). */
  private readonly maintenant = Date.now();

  partPeriode(debut: string, fin: string): number {
    const d = new Date(debut).getTime();
    const f = new Date(fin).getTime();
    if (!(f > d)) {
      return 100;
    }
    return Math.min(100, Math.max(0, ((this.maintenant - d) / (f - d)) * 100));
  }

  partUsage(utilise: number, limite?: number | null): number {
    if (limite == null) {
      return 0;
    }
    return limite === 0 ? 100 : Math.min(100, Math.round((utilise * 100) / limite));
  }

  /** Ouvre le choix : la formule et les modules en cours, a defaut les modules deja actives. */
  ouvrirChoix(): void {
    if (this.suivi()?.etat !== 'ATTENTE') {
      this.suivi.set(null);
    }
    const a = this.abonnement();
    const o = this.offre();
    // La formule en cours n'est reprise que si elle est encore proposee.
    const proposees = o?.formules ?? [];
    const enCours = proposees.find((f) => f.id === a?.formuleId);
    this.formuleId.set(enCours?.id ?? proposees.find((f) => f.miseEnAvant)?.id ?? proposees[0]?.id ?? null);
    this.periodicite.set((a?.periodicite as Periodicite) ?? 'MENSUEL');
    const actifs = (this.auth.utilisateur()?.modules ?? []) as CodeModule[];
    this.modules.set(a && !a.essai && a.modules.length ? [...a.modules] : [...actifs]);
    this.moyen = 'MOBILE_MONEY';
    this.reference = '';
    this.note = '';
    this.preuve = null;
    this.mode.set(this.offre()?.paiementEnLigne ? 'en-ligne' : 'declaration');
    this.succes.set(null);
    this.erreur.set(null);
    this.choix.set(true);
  }

  declarer(): void {
    const formuleId = this.formuleId();
    if (!formuleId || !this.modules().length) {
      this.erreur.set('Choisissez une formule et au moins un module.');
      return;
    }
    if (!this.reference.trim() && !this.preuve) {
      this.erreur.set('Indiquez la reference du paiement ou joignez une preuve : la plateforme en a besoin pour le retrouver.');
      return;
    }
    this.enCours.set(true);
    this.erreur.set(null);
    this.service.declarer({
      formuleId, periodicite: this.periodicite(), modules: this.modules(), moyen: this.moyen,
      reference: this.reference.trim() || null, note: this.note.trim() || null
    }).subscribe({
      next: (p) => {
        const fin = (avertissement?: string) => {
          this.enCours.set(false);
          this.choix.set(false);
          this.succes.set('Paiement declare. Il sera verifie par la plateforme ; votre abonnement s\'ouvrira des sa validation.'
            + (avertissement ? ' ' + avertissement : ''));
          this.charger();
        };
        if (!this.preuve) {
          fin();
          return;
        }
        this.service.joindrePreuve(p.id, this.preuve).subscribe({
          next: () => fin(),
          error: (r) => {
            const raison = message(r, 'La preuve n\'a pas pu etre envoyee.');
            if (this.reference.trim()) {
              // La reference suffit a retrouver le paiement : la declaration reste, la preuve se joindra depuis l'historique.
              fin(`Attention : ${raison} Joignez-la depuis l'historique.`);
              return;
            }
            // Sans reference ni preuve, la declaration ne vaut rien : on la retire.
            this.service.annuler(p.id).subscribe({
              complete: () => {
                this.enCours.set(false);
                this.erreur.set(`${raison} Paiement non declare : reessayez ou indiquez la reference.`);
                this.charger();
              },
              error: () => {
                this.enCours.set(false);
                this.erreur.set(`${raison} Joignez la preuve depuis l'historique ou annulez la declaration.`);
                this.charger();
              }
            });
          }
        });
      },
      error: (r) => {
        this.enCours.set(false);
        this.erreur.set(message(r, 'Declaration impossible.'));
      }
    });
  }

  /** Envoie la demande de paiement sur le telephone, puis suit sa validation. */
  payerEnLigne(): void {
    const formuleId = this.formuleId();
    if (!formuleId || !this.modules().length) {
      this.erreur.set('Choisissez une formule et au moins un module.');
      return;
    }
    if (!/^(\+?228)?[279]\d{7}$/.test(this.telephone.replace(/[\s.-]/g, ''))) {
      this.erreur.set('Numero mobile money invalide : 8 chiffres commencant par 2, 7 ou 9.');
      return;
    }
    this.enCours.set(true);
    this.erreur.set(null);
    this.service.payerEnLigne({
      formuleId, periodicite: this.periodicite(), modules: this.modules(), reseau: this.reseau, telephone: this.telephone
    }).subscribe({
      next: (p) => {
        // La fenetre reste ouverte : le paiement n'est fini qu'une fois valide sur le telephone.
        this.enCours.set(false);
        this.suivre(p);
        this.charger();
      },
      error: (r) => {
        this.enCours.set(false);
        this.erreur.set(message(r, 'Paiement impossible pour le moment.'));
      }
    });
  }

  /** Verifie le paiement toutes les 5 secondes pendant 5 minutes, puis laisse le serveur prendre le relais. */
  suivre(p: PaiementAbonnement): void {
    this.arreterSuivi();
    this.attente.set(p);
    this.suivi.set({ p, reseau: this.reseau, etat: 'ATTENTE' });
    this.succes.set(null);
    this.debutAttente = Date.now();
    this.ecoule.set(0);
    this.finAttente = Date.now() + 5 * 60 * 1000;
    this.minuteur = setInterval(() => {
      this.ecoule.set(Math.round((Date.now() - this.debutAttente) / 1000));
      if (this.ecoule() % 4 === 0) {
        this.verifier(p, true);
      }
    }, 1000);
  }

  verifier(p: PaiementAbonnement, automatique = false): void {
    this.service.verifierEnLigne(p.id).subscribe({
      next: (maj) => {
        this.paiements.update((l) => l.map((x) => (x.id === maj.id ? maj : x)));
        // Seul le paiement suivi dans la fenetre la fait avancer : une verification depuis l'historique,
        // ou une reponse arrivee apres « Reessayer », ne touche pas au panneau.
        const sv = this.suivi();
        const suivi = !!sv && sv.etat === 'ATTENTE' && sv.p.id === maj.id;
        if (maj.statut === 'VALIDE') {
          const texte = 'Paiement recu : votre abonnement est ouvert jusqu\'au '
            + new Date(maj.periodeFin ?? '').toLocaleDateString('fr-FR') + '. Le recu et la facture sont dans l\'historique.';
          if (suivi) {
            this.arreterSuivi();
            this.suivi.set({ p: maj, reseau: sv.reseau, etat: 'VALIDE', message: texte });
          }
          this.succes.set(texte);
          this.charger();
        } else if (maj.statut === 'REJETE') {
          const texte = maj.motifRejet ?? 'Le paiement n\'a pas abouti.';
          if (suivi) {
            this.arreterSuivi();
            this.suivi.set({ p: maj, reseau: sv.reseau, etat: 'REJETE', message: texte });
          }
          // Fenetre ouverte sur ce paiement : le panneau le dit deja.
          if (!suivi || !this.choix()) {
            this.erreur.set(texte);
          }
          this.charger();
        } else if (suivi && automatique && Date.now() > this.finAttente) {
          // Plus de suivi a l'ecran apres 5 minutes : le serveur prend le relais, un nouveau paiement reste possible.
          this.arreterSuivi();
          this.suivi.set(null);
          this.choix.set(false);
          this.succes.set('Paiement toujours en attente : il sera pris en compte des sa validation sur le telephone.'
            + ' Vous pouvez le verifier depuis l\'historique.');
        }
      },
      error: (r) => {
        if (!automatique) {
          this.erreur.set(message(r, 'Verification impossible pour le moment.'));
        }
      }
    });
  }

  private arreterSuivi(): void {
    if (this.minuteur) {
      clearInterval(this.minuteur);
      this.minuteur = undefined;
    }
    this.attente.set(null);
  }

  annuler(p: PaiementAbonnement): void {
    this.service.annuler(p.id).subscribe({
      next: () => {
        this.succes.set('Declaration annulee.');
        this.charger();
      },
      error: (r) => this.erreur.set(message(r, 'Annulation impossible.'))
    });
  }

  joindre(p: PaiementAbonnement, evenement: Event): void {
    const fichier = (evenement.target as HTMLInputElement).files?.[0];
    if (!fichier) {
      return;
    }
    this.service.joindrePreuve(p.id, fichier).subscribe({
      next: (maj) => this.paiements.update((l) => l.map((x) => (x.id === maj.id ? maj : x))),
      error: (r) => this.erreur.set(message(r, 'Envoi de la preuve impossible.'))
    });
  }

  voirPreuve(p: PaiementAbonnement): void {
    ouvrirFichier(this.service.preuve(p.id), p.preuveNom ?? 'preuve');
  }

  imprimer(p: PaiementAbonnement): void {
    imprimerFactureAbonnement(p, environment.nomPlateforme, this.offre()?.parametres.mentionsFacture);
  }

  logoReseau(code?: string | null): string {
    return (this.reseaux.find((r) => r.code === (code ?? this.reseau)) ?? this.reseaux[0]).logo;
  }

  libellesListe(codes: string[]): string {
    return codes.map((c) => LIBELLES_MODULES[c] ?? c).join(', ');
  }
}
