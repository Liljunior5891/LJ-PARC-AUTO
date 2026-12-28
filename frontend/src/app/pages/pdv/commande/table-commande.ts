import { Injectable, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { TablePlan } from '../../../core/models/restauration';
import { OperationService } from '../../../core/operation/operation.service';
import { RestaurationService } from '../../../core/services/restauration.service';
import { CommandeOuverte } from './commande-ouverte';

/** La place de la commande en salle : couverts, changement et reunion de tables, annulation. */
@Injectable()
export class TableCommande {
  private readonly service = inject(RestaurationService);
  private readonly router = inject(Router);
  /** Confirmation des operations importantes (envoi, validation, deplacement, encaissement). */
  private readonly operation = inject(OperationService);
  private readonly courante = inject(CommandeOuverte);

  // Transfert, couverts, annulation
  readonly transfert = signal<TablePlan[] | null>(null);

  /** La table choisie se joint a la commande, au lieu de la recevoir. */
  readonly reunion = signal(false);

  readonly reglages = signal(false);
  couverts: number | null = null;

  ouvrirReglages(): void {
    this.couverts = this.courante.commande()?.resume.couverts ?? null;
    this.courante.erreur.set(null);
    this.reglages.set(true);
  }

  enregistrerCouverts(): void {
    this.courante.executer(this.service.modifier(this.courante.id, { couverts: this.couverts || null, note: this.courante.commande()?.note }), () =>
      this.reglages.set(false)
    );
  }

  demanderTransfert(reunion = false): void {
    this.reunion.set(reunion);
    this.reglages.set(false);
    this.service.plan().subscribe({
      next: (plan) => this.transfert.set(plan.salles.flatMap((s) => s.tables).filter((t) => !t.commande)),
      error: (e) => this.courante.erreur.set(this.courante.message(e, 'Chargement des tables impossible.'))
    });
  }

  separer(tableId: number): void {
    this.courante.executer(this.service.separerTable(this.courante.id, tableId));
  }

  async transferer(t: TablePlan): Promise<void> {
    if (this.reunion()) {
      this.courante.executer(this.service.reunirTable(this.courante.id, t.table.id), () => {
        this.transfert.set(null);
        this.courante.information.set(`Table ${t.table.nom} reunie : une seule commande et une seule addition.`);
      });
      return;
    }
    const accepte = await this.operation.demander({ titre: `Deplacer la commande sur la table ${t.table.nom} ?`,
      libelleAction: 'Deplacer' });
    if (!accepte) {
      return;
    }
    this.courante.executer(this.service.transferer(this.courante.id, t.table.id), () => {
      this.transfert.set(null);
      this.courante.information.set(`Commande deplacee sur la table ${t.table.nom}.`);
    });
  }

  annulerCommande(): void {
    this.courante.executer(this.service.annuler(this.courante.id), (c) => {
      this.reglages.set(false);
      void this.router.navigateByUrl(c.resume.tableId ? '/pdv/salle' : '/pdv/comptoir');
    });
  }
}
