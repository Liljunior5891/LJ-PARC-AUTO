import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { PreinscriptionEcole } from '../../../core/models/ecole';
import { EcoleService } from '../../../core/services/ecole.service';
import { EspaceParentService } from '../../../core/services/espace-parent.service';
import { Modale } from '../../../shared/modale';
import { ouvrirFichier } from '../../../shared/ouvrir-fichier';
import { ChoixEcole, ContexteEcole } from '../contexte-ecole';

/** Demandes de preinscription recues en ligne : pieces, acceptation ou refus. */
@Component({
  selector: 'app-preinscriptions-ecole',
  imports: [FormsModule, DatePipe, Modale, ChoixEcole],
  templateUrl: './preinscriptions-ecole.html',
  styleUrl: '../_ecole.scss'
})
export class PreinscriptionsEcole {
  private readonly service = inject(EcoleService);
  private readonly pagePublique = inject(EspaceParentService);
  readonly ctx = inject(ContexteEcole);
  readonly libelles: Record<string, string> = { ATTENTE: 'À traiter', ACCEPTEE: 'Acceptée', REFUSEE: 'Refusée' };
  readonly liste = signal<PreinscriptionEcole[]>([]);
  readonly statut = signal('ATTENTE');
  /** null tant que la page publique n'a pas repondu. */
  readonly ouverte = signal<boolean | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly filtree = computed(() => this.liste().filter((p) => !this.statut() || p.statut === this.statut()));
  readonly lien = computed(() => {
    const code = this.ctx.etablissement()?.codePublic;
    return code ? `${window.location.origin}/inscription-ecole/${code}` : null;
  });

  readonly fiche = signal<PreinscriptionEcole | null>(null);
  readonly erreurFiche = signal<string | null>(null);
  /** Classes de l'annee demandee. */
  readonly classes = computed(() => {
    const toutes = this.ctx.structure()?.classes ?? [];
    const annee = toutes.find((c) => c.id === this.fiche()?.classeId)?.anneeId;
    return toutes.filter((c) => c.actif && c.anneeId === annee);
  });
  classeId: number | null = null;
  motif = '';

  charger(): void {
    const e = this.ctx.etablissement();
    if (!e) {
      this.liste.set([]);
      return;
    }
    this.service.preinscriptions(e.id).subscribe({
      next: (l) => this.liste.set(l),
      error: (x) => this.erreur.set(x?.error?.message ?? 'Chargement impossible.')
    });
    this.pagePublique.preinscription(e.codePublic).subscribe({
      next: () => this.ouverte.set(true),
      error: (x) => this.ouverte.set(x?.status === 404 ? false : null)
    });
  }

  copier(): void {
    navigator.clipboard.writeText(this.lien()!).then(() => this.succes.set('Lien copié : envoyez-le aux parents.'),
      () => window.prompt('Copiez ce lien :', this.lien()!));
  }

  ouvrir(p: PreinscriptionEcole): void {
    this.fiche.set(p);
    this.erreurFiche.set(null);
    this.classeId = p.classeId;
    this.motif = '';
  }

  voir(x: { id: number; nom: string }): void {
    ouvrirFichier(this.service.piecePreinscription(x.id), x.nom);
  }

  accepter(): void {
    this.service.accepterPreinscription(this.fiche()!.id, this.classeId!).subscribe({
      next: (i) => this.fermer(`${i.eleve} est inscrit(e) en ${i.classe}, matricule ${i.matricule}`
        + `${i.motDePasseEleve ? ` (mot de passe de l'espace élève : ${i.motDePasseEleve}, à noter maintenant)` : ''}.`),
      error: (e) => this.erreurFiche.set(e?.error?.message ?? 'Inscription impossible.')
    });
  }

  refuser(): void {
    this.service.refuserPreinscription(this.fiche()!.id, this.motif.trim()).subscribe({
      next: () => this.fermer('Demande refusée.'),
      error: (e) => this.erreurFiche.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  private fermer(message: string): void {
    this.fiche.set(null);
    this.succes.set(message);
    this.charger();
  }
}
