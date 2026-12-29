import { DatePipe, DecimalPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable } from 'rxjs';
import { ReversementsService } from '../../core/services/reversements.service';
import {
  LIBELLE_MOYEN_REVERSEMENT,
  LIBELLE_STATUT_REVERSEMENT,
  MoyenReversement,
  VueReversementsEntreprise
} from '../../core/models/reversements';
import { IconeTrait } from '../../shared/icone-trait';
import { Modale } from '../../shared/modale';

/**
 * Ventes payees en ligne : l'argent arrive chez Nova, qui le reverse a l'entreprise a sa
 * demande, commission deduite. Une commande compte dans le solde une fois livree ou retiree.
 */
@Component({
  selector: 'app-reversements',
  imports: [FormsModule, DecimalPipe, DatePipe, IconeTrait, Modale],
  styleUrl: './marketplace.scss',
  template: `
    <div class="entete-page">
      <div>
        <h1>Reversements</h1>
        <p class="sous-titre">Ventes payees en ligne : encaissees par Nova, reversees a votre demande</p>
      </div>
      @if (vue(); as v) {
        <button class="bouton" type="button" [disabled]="v.solde.disponible <= 0 || enCours()" (click)="ouvrirDemande()">
          Demander un reversement
        </button>
      }
    </div>

    @if (erreur() && !demande()) { <div class="message erreur">{{ erreur() }}</div> }
    @if (info()) { <div class="message succes">{{ info() }}</div> }

    @if (vue(); as v) {
      @if (v.solde.disponible < 0) {
        <div class="message avertissement">
          Solde negatif : une commande deja reversee a ete annulee puis remboursee au client par Nova.
          Ce montant sera deduit de vos prochaines ventes en ligne.
        </div>
      }
      <section class="cartes-apercu">
        <div class="carte-apercu vert" [class.calme]="!v.solde.disponible">
          <span class="icone" aria-hidden="true"><app-icone-trait nom="portefeuille" /></span>
          <span class="textes"><span class="libelle">Disponible</span>
            <strong>{{ v.solde.disponible | number: '1.0-0' }}<em> F</em></strong>
            <small>{{ v.solde.scolarite || v.solde.hotel ? 'encaisse en ligne' : 'commandes livrees' }}, a demander</small></span>
        </div>
        <div class="carte-apercu orange" [class.calme]="!v.solde.enAttenteLivraison">
          <span class="icone" aria-hidden="true"><app-icone-trait nom="sablier" /></span>
          <span class="textes"><span class="libelle">En attente de livraison</span>
            <strong>{{ v.solde.enAttenteLivraison | number: '1.0-0' }}<em> F</em></strong>
            <small>payees, pas encore remises</small></span>
        </div>
        @if (v.solde.scolarite) {
          <div class="carte-apercu violet">
            <span class="icone" aria-hidden="true"><app-icone-trait nom="diplome" /></span>
            <span class="textes"><span class="libelle">Scolarite en ligne</span>
              <strong>{{ v.solde.scolarite | number: '1.0-0' }}<em> F</em></strong>
              <small>payee par les parents, sans commission</small></span>
          </div>
        }
        @if (v.solde.hotel) {
          <div class="carte-apercu violet">
            <span class="icone" aria-hidden="true"><app-icone-trait nom="lit" /></span>
            <span class="textes"><span class="libelle">Acomptes d'hotel</span>
              <strong>{{ v.solde.hotel | number: '1.0-0' }}<em> F</em></strong>
              <small>reservations en ligne, sans commission</small></span>
          </div>
        }
        <div class="carte-apercu bleu" [class.calme]="!v.solde.reverse && !v.solde.demande">
          <span class="icone" aria-hidden="true"><app-icone-trait nom="transfert" /></span>
          <span class="textes"><span class="libelle">Deja reverse</span>
            <strong>{{ v.solde.reverse | number: '1.0-0' }}<em> F</em></strong>
            <small>{{ v.solde.demande ? (v.solde.demande | number: '1.0-0') + ' F demandes' : 'aucune demande en cours' }}</small></span>
        </div>
        <div class="carte-apercu violet" [class.calme]="!v.solde.commission">
          <span class="icone" aria-hidden="true"><app-icone-trait nom="recu" /></span>
          <span class="textes"><span class="libelle">Commission Nova</span>
            <strong>{{ v.solde.commission | number: '1.0-0' }}<em> F</em></strong>
            <small>taux actuel {{ v.tauxCommission | number: '1.0-2' }} %</small></span>
        </div>
      </section>

      <div class="carte" style="margin-top: 1rem">
        <h2>Demandes de reversement</h2>
        <div class="tableau-conteneur">
          <table class="tableau">
            <thead><tr><th>Date</th><th class="numerique">Montant</th><th>Vers</th><th>Statut</th><th></th></tr></thead>
            <tbody>
              @for (r of v.reversements; track r.id) {
                <tr>
                  <td>{{ r.demandeLe | date: 'dd/MM/yyyy HH:mm' }}<small class="bloc">{{ r.demandePar }}</small></td>
                  <td class="numerique">{{ r.montant | number: '1.0-0' }} F</td>
                  <td>{{ moyens[r.moyen] }}<small class="bloc">{{ r.coordonnees }}</small></td>
                  <td>
                    {{ statuts[r.statut] }}
                    @if (r.reference) { <small class="bloc">Ref. {{ r.reference }}</small> }
                    @if (r.motif) { <small class="bloc">{{ r.motif }}</small> }
                  </td>
                  <td>
                    @if (r.statut === 'DEMANDE') {
                      <button class="bouton secondaire petit" type="button" [disabled]="enCours()" (click)="annuler(r.id)">Annuler</button>
                    }
                  </td>
                </tr>
              } @empty {
                <tr><td colspan="5"><div class="message vide">Aucune demande pour le moment.</div></td></tr>
              }
            </tbody>
          </table>
        </div>
      </div>

      <div class="carte" style="margin-top: 1rem">
        <h2>Commandes payees en ligne</h2>
        <div class="tableau-conteneur">
          <table class="tableau">
            <thead>
              <tr><th>Commande</th><th>Client</th><th class="numerique">Paye</th><th class="numerique">Commission</th>
                <th class="numerique">A reverser</th><th>Etat</th></tr>
            </thead>
            <tbody>
              @for (c of v.commandes; track c.id) {
                <tr>
                  <td><strong>{{ c.numero }}</strong><small class="bloc">{{ c.date | date: 'dd/MM/yyyy HH:mm' }}</small></td>
                  <td>{{ c.client }}</td>
                  <td class="numerique">{{ c.total | number: '1.0-0' }} F</td>
                  <td class="numerique">{{ c.commission | number: '1.0-0' }} F</td>
                  <td class="numerique">{{ c.statut === 'ANNULEE' ? '—' : (c.net | number: '1.0-0') + ' F' }}</td>
                  <td>{{ etat(c.statut, c.statutPaiement) }}</td>
                </tr>
              } @empty {
                <tr><td colspan="6"><div class="message vide">Aucune commande payee en ligne.</div></td></tr>
              }
            </tbody>
          </table>
        </div>
      </div>
    }

    @if (demande()) {
      <app-modale titre="Demander un reversement" [sousTitre]="'Disponible : ' + ((vue()?.solde?.disponible ?? 0) | number: '1.0-0') + ' F'"
                  largeur="560px" [erreur]="erreur()" (ferme)="demande.set(false)">
        <div class="grille-formulaire">
          <div class="champ">
            <label for="rv-montant">Montant (F)</label>
            <input id="rv-montant" type="number" min="1" step="1" [(ngModel)]="montant" />
          </div>
          <div class="champ">
            <label for="rv-moyen">Recevoir par</label>
            <select id="rv-moyen" [(ngModel)]="moyen">
              <option value="MOBILE_MONEY">Mobile money</option>
              <option value="VIREMENT">Virement bancaire</option>
            </select>
          </div>
          <div class="champ champ-pleine">
            <label for="rv-coord">{{ moyen === 'MOBILE_MONEY' ? 'Numero et reseau (ex. 90 12 34 56, T-Money)' : 'Banque, titulaire et numero de compte (RIB)' }}</label>
            <input id="rv-coord" maxlength="150" [(ngModel)]="coordonnees" />
          </div>
        </div>
        <div class="actions-formulaire">
          <button class="bouton secondaire annuler" type="button" (click)="demande.set(false)">Retour</button>
          <button class="bouton" type="button" [disabled]="enCours()" (click)="envoyer()">Envoyer la demande</button>
        </div>
      </app-modale>
    }
  `
})
export class Reversements implements OnInit {
  private readonly reversements = inject(ReversementsService);

  readonly statuts = LIBELLE_STATUT_REVERSEMENT;
  readonly moyens = LIBELLE_MOYEN_REVERSEMENT;
  readonly vue = signal<VueReversementsEntreprise | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly info = signal<string | null>(null);
  readonly enCours = signal(false);
  readonly demande = signal(false);
  montant: number | null = null;
  moyen: MoyenReversement = 'MOBILE_MONEY';
  coordonnees = '';

  ngOnInit(): void {
    this.reversements.lire().subscribe({
      next: (v) => this.vue.set(v),
      error: (e: HttpErrorResponse) => this.erreur.set(e.error?.message ?? 'Lecture impossible.')
    });
  }

  ouvrirDemande(): void {
    this.erreur.set(null);
    this.info.set(null);
    this.montant = this.vue()?.solde.disponible ?? null;
    this.demande.set(true);
  }

  envoyer(): void {
    if (!this.montant || this.montant <= 0 || !this.coordonnees.trim()) {
      this.erreur.set('Indiquez le montant et ou recevoir l\'argent.');
      return;
    }
    this.executer(this.reversements.demander(this.montant, this.moyen, this.coordonnees.trim()), 'Demande envoyee a Nova.');
  }

  annuler(id: number): void {
    this.executer(this.reversements.annuler(id), 'Demande annulee.');
  }

  etat(statut: string, paiement: string): string {
    if (statut === 'ANNULEE') {
      return paiement === 'REMBOURSEE' ? 'Annulee, client rembourse' : 'Annulee, remboursement par Nova';
    }
    return statut === 'LIVREE' ? 'Livree : dans le solde' : 'En cours : en attente de livraison';
  }

  private executer(requete: Observable<VueReversementsEntreprise>, message: string): void {
    this.enCours.set(true);
    this.erreur.set(null);
    this.info.set(null);
    requete.subscribe({
      next: (v) => {
        this.vue.set(v);
        this.enCours.set(false);
        this.demande.set(false);
        this.info.set(message);
      },
      error: (e: HttpErrorResponse) => {
        this.enCours.set(false);
        this.erreur.set(e.error?.message ?? 'Operation impossible.');
      }
    });
  }
}
