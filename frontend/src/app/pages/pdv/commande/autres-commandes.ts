import { Injectable, computed, inject, signal } from '@angular/core';
import { AuthService } from '../../../core/auth/auth.service';
import { CommandeResume } from '../../../core/models/restauration';
import { RestaurationService } from '../../../core/services/restauration.service';

/** Le panneau des commandes en cours : filtrees, retrouvees et classees par urgence. */
@Injectable()
export class AutresCommandes {
  private readonly service = inject(RestaurationService);
  private readonly auth = inject(AuthService);

  /** Les autres commandes en cours, en bas de l'ecran. */
  readonly enCours = signal<CommandeResume[]>([]);

  // Panneau des commandes en cours
  readonly tiroir = signal(false);

  readonly rechercheCommandes = signal('');
  readonly filtreCommandes = signal<'toutes' | 'urgentes' | 'salle' | 'comptoir' | 'en-ligne'>('toutes');

  readonly filtres: { valeur: 'toutes' | 'urgentes' | 'salle' | 'comptoir' | 'en-ligne'; libelle: string }[] = [
    { valeur: 'toutes', libelle: 'Toutes' },
    { valeur: 'urgentes', libelle: 'A traiter' },
    { valeur: 'salle', libelle: 'En salle' },
    { valeur: 'comptoir', libelle: 'Comptoir' },
    // Point de vente avec Marketplace seulement.
    ...(this.auth.aModule('MARKETPLACE') ? [{ valeur: 'en-ligne' as const, libelle: 'En ligne' }] : [])
  ];

  /** Commandes qui attendent un geste : demande du client, plats prets a servir, addition a encaisser. */
  readonly urgentes = computed(() => this.enCours().filter((o) => this.rang(o) <= 2).length);

  /**
   * Commandes du panneau, filtrees puis regroupees par etat, de la plus
   * urgente a la plus calme ; dans un groupe, la plus ancienne d'abord.
   */
  readonly groupesCommandes = computed(() => {
    const motif = this.rechercheCommandes().trim().toLowerCase();
    const filtre = this.filtreCommandes();
    const retenues = this.enCours()
      .filter((o) => this.retenue(o, filtre))
      .filter((o) => !motif || o.repere.toLowerCase().includes(motif) || o.numero.toLowerCase().includes(motif)
        || o.serveurNom.toLowerCase().includes(motif))
      .sort((a, b) => this.rang(a) - this.rang(b) || a.ouverteLe.localeCompare(b.ouverteLe));
    const titres = ['A valider / appels', 'Prets a servir', 'Addition demandee', 'Articles a envoyer', 'En cuisine', 'Servies'];
    const classes = ['demande', 'pret', 'addition', 'attente', 'cuisine', 'servi'];
    return titres
      .map((titre, rang) => ({ titre, classe: classes[rang], commandes: retenues.filter((o) => this.rang(o) === rang) }))
      .filter((g) => g.commandes.length > 0);
  });

  compte(filtre: 'toutes' | 'urgentes' | 'salle' | 'comptoir' | 'en-ligne'): number {
    return this.enCours().filter((o) => this.retenue(o, filtre)).length;
  }

  /** Ce qui se passe sur la commande, en quelques mots. */
  detailEtat(o: CommandeResume): string {
    if (o.appel === 'ADDITION') {
      return 'Le client demande l\'addition';
    }
    if (o.appel === 'SERVEUR') {
      return 'Le client appelle un serveur';
    }
    if (o.aValider > 0) {
      return o.enLigne ? `Commande en ligne : ${o.aValider} article(s) a valider`
        : `${o.aValider} article(s) a valider par la caisse`;
    }
    if (o.pretes > 0) {
      return `${o.pretes} article(s) pret(s) a servir`;
    }
    if (o.additionLe) {
      return 'Addition imprimee, en attente du reglement';
    }
    if (o.aEnvoyer > 0) {
      return `${o.aEnvoyer} article(s) pas encore envoye(s)`;
    }
    if (o.enPreparation > 0) {
      return `${o.enPreparation} article(s) en preparation`;
    }
    return o.total > 0 ? `reste ${Math.round(o.resteAPayer).toLocaleString('fr-FR')} F a regler` : 'aucun article';
  }

  private retenue(o: CommandeResume, filtre: 'toutes' | 'urgentes' | 'salle' | 'comptoir' | 'en-ligne'): boolean {
    switch (filtre) {
      case 'urgentes':
        return this.rang(o) <= 2;
      case 'salle':
        return !!o.tableId;
      case 'comptoir':
        return !o.tableId && !o.enLigne;
      case 'en-ligne':
        return !!o.enLigne;
      default:
        return true;
    }
  }

  /** Rang d'urgence : 0 demande du client, 1 pret a servir, 2 addition, 3 a envoyer, 4 en cuisine, 5 servi. */
  private rang(o: CommandeResume): number {
    if (o.aValider > 0 || o.appel) {
      return 0;
    }
    if (o.pretes > 0) {
      return 1;
    }
    if (o.additionLe) {
      return 2;
    }
    if (o.aEnvoyer > 0) {
      return 3;
    }
    return o.enPreparation > 0 ? 4 : 5;
  }

  chargerEnCours(): void {
    this.service.plan().subscribe({
      next: (plan) => this.enCours.set([
        // Des tables reunies partagent une commande : elle ne figure qu'une fois.
        ...plan.salles.flatMap((s) => s.tables).filter((t) => t.commande?.tableId === t.table.id)
          .map((t) => t.commande).filter((c): c is CommandeResume => !!c?.id),
        ...plan.sansTable
      ]),
      error: () => undefined
    });
  }
}
