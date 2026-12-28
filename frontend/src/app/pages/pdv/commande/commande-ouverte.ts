import { Injectable, computed, inject, signal } from '@angular/core';
import { AuthService } from '../../../core/auth/auth.service';
import { CommandeDetail } from '../../../core/models/restauration';
import { erreurReseau } from '../../../core/services/agences-hors-ligne.service';
import { PdvHorsLigneService } from '../../../core/services/pdv-hors-ligne.service';
import { RestaurationService } from '../../../core/services/restauration.service';
import { SessionTravailService } from '../../../core/services/session-travail.service';

/** La commande affichee : ses lignes par etat, sa lecture au serveur et chaque changement qui lui est envoye. */
@Injectable()
export class CommandeOuverte {
  private readonly service = inject(RestaurationService);
  private readonly auth = inject(AuthService);
  /** Coupure du reseau : le comptoir propose la caisse hors ligne (memes copies du catalogue). */
  readonly horsLigne = inject(PdvHorsLigneService);
  // Session ouverte par un gerant sur laquelle le poste encaisse : indefinie tant qu'elle n'est pas lue, nulle si aucune
  private readonly sessions = inject(SessionTravailService);

  /** Seule la caisse envoie en preparation ; le serveur lui transmet ses commandes. */
  readonly peutEnvoyer = this.auth.aRole('ADMIN', 'GERANT', 'CAISSIER');

  readonly commande = signal<CommandeDetail | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly information = signal<string | null>(null);
  readonly occupe = signal(false);

  readonly nombreLignes = computed(() =>
    (this.commande()?.lignes ?? []).filter((l) => l.statut !== 'ANNULEE').length
  );

  readonly session = this.sessions.courante;

  /** Aucune caisse ouverte pour l'utilisateur : rien ne bouge en salle (le serveur le refuse aussi). */
  readonly salleFermee = computed(() => this.sessions.ouvertes()?.length === 0);

  id = 0;
  readonly enAttente = computed(() => this.commande()?.lignes.filter((l) => l.statut === 'BROUILLON') ?? []);

  /** Articles commandes par le client depuis le code QR, en attente de validation. */
  readonly proposees = computed(() => this.commande()?.lignes.filter((l) => l.statut === 'PROPOSEE') ?? []);

  readonly totalProposees = computed(() => this.proposees().reduce((s, l) => s + l.total, 0));

  /** Articles transmis par le serveur (et non commandes par le client) parmi ceux a valider. */
  readonly transmisParServeur = computed(() => this.proposees().some((l) => l.origine === 'SERVEUR'));

  readonly envoyees = computed(() =>
    (this.commande()?.lignes.filter((l) => l.statut !== 'BROUILLON' && l.statut !== 'PROPOSEE') ?? [])
      .slice()
      .sort((a, b) => (b.envoi ?? 0) - (a.envoi ?? 0) || a.id - b.id)
  );

  readonly pretes = computed(() => this.envoyees().filter((l) => l.statut === 'PRETE'));

  /** Articles partis en preparation et pas encore servis : la commande ne s'encaisse qu'une fois tout servi. */
  readonly nonServies = computed(() =>
    this.envoyees().filter((l) => !l.payee && (l.statut === 'A_PREPARER' || l.statut === 'EN_PREPARATION' || l.statut === 'PRETE'))
  );

  /** Encaissement possible : rien en attente d'envoi, tout servi, une caisse choisie. */
  readonly encaissable = computed(() => !!this.session() && this.enAttente().length === 0 && this.nonServies().length === 0);

  readonly aPayer = computed(() => this.envoyees().filter((l) => !l.payee && l.statut !== 'ANNULEE'));
  readonly totalAttente = computed(() => this.enAttente().reduce((s, l) => s + l.total, 0));
  readonly ouverte = computed(() => this.commande()?.resume.statut === 'OUVERTE');

  /** Commande vide d'une vente au comptoir, avant le premier article. */
  nouvelleVente(): CommandeDetail {
    return {
      resume: {
        id: 0, numero: '', repere: 'Vente au comptoir', serveurNom: this.auth.utilisateur()?.nomComplet ?? '',
        statut: 'OUVERTE', ouverteLe: new Date().toISOString(), total: 0, resteAPayer: 0,
        aEnvoyer: 0, enPreparation: 0, pretes: 0, aValider: 0
      },
      lignes: []
    };
  }

  charger(): void {
    if (this.id === 0) {
      return;
    }
    this.service.commande(this.id).subscribe({
      next: (commande) => this.commande.set(commande),
      error: (e) => this.erreur.set(this.message(e, 'Commande introuvable.'))
    });
  }

  executer(appel: ReturnType<RestaurationService['commande']>, ensuite?: (c: CommandeDetail) => void): void {
    this.occupe.set(true);
    this.erreur.set(null);
    appel.subscribe({
      next: (commande) => {
        this.occupe.set(false);
        this.commande.set(commande);
        ensuite?.(commande);
      },
      error: (e) => {
        this.occupe.set(false);
        if (erreurReseau(e)) {
          this.horsLigne.signalerCoupure();
        }
        this.erreur.set(this.message(e, 'Operation impossible.'));
      }
    });
  }

  message(reponse: unknown, defaut: string): string {
    return (reponse as { error?: { message?: string } })?.error?.message ?? defaut;
  }
}
