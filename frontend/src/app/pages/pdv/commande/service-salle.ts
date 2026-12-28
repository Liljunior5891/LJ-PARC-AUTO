import { Injectable, inject } from '@angular/core';
import { LigneCommande } from '../../../core/models/restauration';
import { OperationService } from '../../../core/operation/operation.service';
import { RestaurationService } from '../../../core/services/restauration.service';
import { SocieteService } from '../../../core/services/societe.service';
import { imprimerAddition } from '../../../shared/ticket-pdv';
import { CommandeOuverte } from './commande-ouverte';

/** Le service de la table : envoi en preparation, demandes du client, plats servis, addition. */
@Injectable()
export class ServiceSalle {
  private readonly service = inject(RestaurationService);
  private readonly societeService = inject(SocieteService);
  /** Confirmation des operations importantes (envoi, validation, deplacement, encaissement). */
  private readonly operation = inject(OperationService);
  private readonly courante = inject(CommandeOuverte);

  /** La caisse envoie en preparation ; le serveur transmet a la caisse. */
  async envoyer(): Promise<void> {
    const accepte = await this.operation.demander(this.courante.peutEnvoyer
      ? { titre: 'Envoyer la commande en preparation ?', message: 'Les articles partent sur les ecrans de la cuisine et du bar.',
          libelleAction: 'Envoyer' }
      : { titre: 'Transmettre la commande a la caisse ?', message: 'La caisse la validera avant son envoi en preparation.',
          libelleAction: 'Transmettre' });
    if (!accepte) {
      return;
    }
    if (!this.courante.peutEnvoyer) {
      this.courante.executer(this.service.transmettre(this.courante.id), () =>
        this.courante.information.set('Commande transmise a la caisse : elle partira en preparation des sa validation.'));
      return;
    }
    this.courante.executer(this.service.envoyer(this.courante.id), () => this.courante.information.set('Commande envoyee en preparation.'));
  }

  async validerDemandes(): Promise<void> {
    const accepte = await this.operation.demander({ titre: 'Valider la commande ?',
      message: 'Les articles demandes partent en preparation.', libelleAction: 'Valider' });
    if (!accepte) {
      return;
    }
    this.courante.executer(this.service.validerDemandes(this.courante.id), () =>
      this.courante.information.set('Commande validee et envoyee en preparation.'));
  }

  refuserDemandes(): void {
    const serveur = this.courante.transmisParServeur();
    this.courante.executer(this.service.refuserDemandes(this.courante.id), () => this.courante.information.set(serveur
      ? 'Commande refusee : les articles du serveur reviennent a corriger.'
      : 'Commande du client refusee.'));
  }

  priseEnCompte(): void {
    this.courante.executer(this.service.priseEnCompte(this.courante.id));
  }

  servir(ligne?: LigneCommande): void {
    this.courante.executer(this.service.servir(this.courante.id, ligne ? [ligne.id] : undefined));
  }

  annulerLigne(ligne: LigneCommande): void {
    this.courante.executer(this.service.annulerLigne(this.courante.id, ligne.id));
  }

  imprimerAddition(): void {
    this.courante.executer(this.service.addition(this.courante.id), (commande) => {
      this.societeService.lire().subscribe({
        next: (societe) => imprimerAddition(commande, societe),
        error: () => imprimerAddition(commande, null)
      });
    });
  }
}
