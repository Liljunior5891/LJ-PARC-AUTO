import { DatePipe, DecimalPipe } from '@angular/common';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  CommandePayeeEnLigne,
  LIBELLE_MOYEN_REVERSEMENT,
  LIBELLE_STATUT_REVERSEMENT,
  Reversement,
  VueReversementsPlateforme
} from '../../core/models/reversements';
import { IconeTrait } from '../../shared/icone-trait';
import { Modale } from '../../shared/modale';

type Action =
  | { type: 'payer'; reversement: Reversement }
  | { type: 'refuser'; reversement: Reversement }
  | { type: 'rembourser'; commande: CommandePayeeEnLigne }
  | { type: 'rembourserPaiement'; paiement: VueReversementsPlateforme['paiementsARembourser'][number] };

/**
 * Argent des ventes en ligne de la Marketplace, encaisse sur le compte PayGate de Nova :
 * commission, demandes de reversement des entreprises et remboursements des clients.
 */
@Component({
  selector: 'app-reversements-plateforme',
  imports: [FormsModule, DecimalPipe, DatePipe, IconeTrait, Modale],
  template: `
    <div class="entete-page">
      <div>
        <h1>Reversements Marketplace</h1>
        <p class="sous-titre">Ventes en ligne encaissees par Nova, a reverser aux entreprises (frais PayGate a la charge de Nova)</p>
      </div>
    </div>

    @if (erreur() && !action()) { <div class="message erreur">{{ erreur() }}</div> }
    @if (info()) { <div class="message succes">{{ info() }}</div> }

    @if (vue(); as v) {
      <section class="cartes-apercu">
        <div class="carte-apercu orange" [class.calme]="!v.demandes.length">
          <span class="icone" aria-hidden="true"><app-icone-trait nom="transfert" /></span>
          <span class="textes"><span class="libelle">Demandes a payer</span><strong>{{ v.demandes.length }}</strong>
            <small>{{ totalDemandes() | number: '1.0-0' }} F</small></span>
        </div>
        <div class="carte-apercu rouge" [class.calme]="!v.aRembourser.length && !v.paiementsARembourser.length">
          <span class="icone" aria-hidden="true"><app-icone-trait nom="alerte" /></span>
          <span class="textes"><span class="libelle">Clients a rembourser</span>
            <strong>{{ v.aRembourser.length + v.paiementsARembourser.length }}</strong>
            <small>commandes annulees, paiements en double</small></span>
        </div>
        <div class="carte-apercu bleu">
          <span class="icone" aria-hidden="true"><app-icone-trait nom="portefeuille" /></span>
          <span class="textes"><span class="libelle">Du aux entreprises</span>
            <strong>{{ totalDu() | number: '1.0-0' }}<em> F</em></strong>
            <small>disponible + en attente de livraison</small></span>
        </div>
        <div class="carte-apercu violet">
          <span class="icone" aria-hidden="true"><app-icone-trait nom="recu" /></span>
          <span class="textes"><span class="libelle">Commission</span>
            <strong>{{ totalCommission() | number: '1.0-0' }}<em> F</em></strong>
            <small>taux {{ v.tauxCommission | number: '1.0-2' }} %</small></span>
        </div>
      </section>

      <div class="carte">
        <h2>Commission sur les ventes en ligne</h2>
        <div class="grille-formulaire">
          <div class="champ">
            <label for="taux">Taux (%), applique aux paiements suivants</label>
            <input id="taux" type="number" min="0" max="50" step="0.5" [(ngModel)]="taux" />
          </div>
        </div>
        <div class="actions-formulaire">
          <button class="bouton" type="button" [disabled]="enCours() || taux === v.tauxCommission" (click)="enregistrerTaux()">Enregistrer</button>
        </div>
      </div>

      <div class="carte">
        <h2>Demandes de reversement</h2>
        <div class="tableau-conteneur">
          <table class="tableau">
            <thead><tr><th>Entreprise</th><th>Date</th><th class="numerique">Montant</th><th>Vers</th><th></th></tr></thead>
            <tbody>
              @for (r of v.demandes; track r.id) {
                <tr>
                  <td><strong>{{ r.entreprise }}</strong><small class="bloc">{{ r.demandePar }}</small></td>
                  <td>{{ r.demandeLe | date: 'dd/MM/yyyy HH:mm' }}</td>
                  <td class="numerique">{{ r.montant | number: '1.0-0' }} F</td>
                  <td>{{ moyens[r.moyen] }}<small class="bloc">{{ r.coordonnees }}</small></td>
                  <td class="actions-ligne">
                    <button class="bouton petit succes" type="button" (click)="ouvrir({ type: 'payer', reversement: r })">Payee</button>
                    <button class="bouton secondaire petit" type="button" (click)="ouvrir({ type: 'refuser', reversement: r })">Refuser</button>
                  </td>
                </tr>
              } @empty {
                <tr><td colspan="5"><div class="message vide">Aucune demande en attente.</div></td></tr>
              }
            </tbody>
          </table>
        </div>
      </div>

      <div class="carte">
        <h2>Commandes a rembourser</h2>
        <div class="tableau-conteneur">
          <table class="tableau">
            <thead><tr><th>Entreprise</th><th>Commande</th><th>Client</th><th class="numerique">Paye</th><th>Paiement</th><th></th></tr></thead>
            <tbody>
              @for (c of v.aRembourser; track c.id) {
                <tr>
                  <td>{{ c.entreprise }}</td>
                  <td><strong>{{ c.numero }}</strong><small class="bloc">{{ c.date | date: 'dd/MM/yyyy HH:mm' }}</small></td>
                  <td>{{ c.client }}</td>
                  <td class="numerique">{{ c.total | number: '1.0-0' }} F</td>
                  <td>{{ c.reseau }}<small class="bloc">{{ c.referencePaiement }}</small></td>
                  <td><button class="bouton petit" type="button" (click)="ouvrir({ type: 'rembourser', commande: c })">Remboursee</button></td>
                </tr>
              } @empty {
                <tr><td colspan="6"><div class="message vide">Aucun client a rembourser.</div></td></tr>
              }
            </tbody>
          </table>
        </div>
      </div>

      <div class="carte">
        <h2>Paiements en double a rembourser</h2>
        <div class="tableau-conteneur">
          <table class="tableau">
            <thead><tr><th>Entreprise</th><th>Commande</th><th>Client</th><th class="numerique">Montant</th><th>Paiement</th><th></th></tr></thead>
            <tbody>
              @for (p of v.paiementsARembourser; track p.reference) {
                <tr>
                  <td>{{ p.entreprise }}</td>
                  <td><strong>{{ p.commande }}</strong><small class="bloc">deja reglee : paye une seconde fois</small></td>
                  <td>{{ p.client }}</td>
                  <td class="numerique">{{ p.montant | number: '1.0-0' }} F</td>
                  <td>{{ p.reference }}<small class="bloc">{{ p.date | date: 'dd/MM/yyyy HH:mm' }}</small></td>
                  <td><button class="bouton petit" type="button" (click)="ouvrir({ type: 'rembourserPaiement', paiement: p })">Rembourse</button></td>
                </tr>
              } @empty {
                <tr><td colspan="6"><div class="message vide">Aucun paiement en double.</div></td></tr>
              }
            </tbody>
          </table>
        </div>
      </div>

      <div class="carte">
        <h2>Soldes des entreprises</h2>
        <div class="tableau-conteneur">
          <table class="tableau">
            <thead>
              <tr><th>Entreprise</th><th class="numerique">Disponible</th><th class="numerique">En attente de livraison</th>
                <th class="numerique">Demande</th><th class="numerique">Deja reverse</th><th class="numerique">Commission</th></tr>
            </thead>
            <tbody>
              @for (e of v.soldes; track e.entrepriseId) {
                <tr>
                  <td>{{ e.entreprise }}</td>
                  <td class="numerique">{{ e.solde.disponible | number: '1.0-0' }} F</td>
                  <td class="numerique">{{ e.solde.enAttenteLivraison | number: '1.0-0' }} F</td>
                  <td class="numerique">{{ e.solde.demande | number: '1.0-0' }} F</td>
                  <td class="numerique">{{ e.solde.reverse | number: '1.0-0' }} F</td>
                  <td class="numerique">{{ e.solde.commission | number: '1.0-0' }} F</td>
                </tr>
              } @empty {
                <tr><td colspan="6"><div class="message vide">Aucune vente payee en ligne pour le moment.</div></td></tr>
              }
            </tbody>
          </table>
        </div>
      </div>

      <div class="carte">
        <h2>Historique des reversements</h2>
        <div class="tableau-conteneur">
          <table class="tableau">
            <thead><tr><th>Entreprise</th><th>Demande le</th><th class="numerique">Montant</th><th>Statut</th><th>Traite</th></tr></thead>
            <tbody>
              @for (r of v.historique; track r.id) {
                <tr>
                  <td>{{ r.entreprise }}</td>
                  <td>{{ r.demandeLe | date: 'dd/MM/yyyy' }}</td>
                  <td class="numerique">{{ r.montant | number: '1.0-0' }} F</td>
                  <td>{{ statuts[r.statut] }}<small class="bloc">{{ r.reference ?? r.motif }}</small></td>
                  <td>{{ r.traiteLe | date: 'dd/MM/yyyy HH:mm' }}<small class="bloc">{{ r.traitePar }}</small></td>
                </tr>
              } @empty {
                <tr><td colspan="5"><div class="message vide">Aucun reversement traite.</div></td></tr>
              }
            </tbody>
          </table>
        </div>
      </div>
    }

    @if (action(); as a) {
      <app-modale [titre]="titreAction(a)" largeur="560px" [erreur]="erreur()" (ferme)="action.set(null)">
        <div class="grille-formulaire">
          <div class="champ champ-pleine">
            @if (a.type === 'refuser') {
              <label for="motif">Motif du refus (vu par l'entreprise)</label>
              <input id="motif" maxlength="255" [(ngModel)]="texte" />
            } @else {
              <label for="reference">Reference du {{ a.type === 'payer' ? 'transfert ou du virement' : 'remboursement' }}</label>
              <input id="reference" maxlength="100" [(ngModel)]="texte" />
            }
          </div>
        </div>
        <div class="actions-formulaire">
          <button class="bouton secondaire annuler" type="button" (click)="action.set(null)">Retour</button>
          <button class="bouton" [class.danger]="a.type === 'refuser'" type="button" [disabled]="enCours()" (click)="valider(a)">Valider</button>
        </div>
      </app-modale>
    }
  `,
  styles: `
    .carte { margin-top: 1rem; }
    h2 { margin: 0 0 0.8rem; font-size: 1.05rem; }
    .actions-ligne { display: flex; gap: 0.4rem; justify-content: flex-end; }
  `
})
export class ReversementsPlateforme implements OnInit {
  private readonly http = inject(HttpClient);
  private readonly api = `${environment.apiUrl}/plateforme/reversements`;

  readonly statuts = LIBELLE_STATUT_REVERSEMENT;
  readonly moyens = LIBELLE_MOYEN_REVERSEMENT;
  readonly vue = signal<VueReversementsPlateforme | null>(null);
  readonly action = signal<Action | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly info = signal<string | null>(null);
  readonly enCours = signal(false);
  taux = 0;
  texte = '';

  ngOnInit(): void {
    this.http.get<VueReversementsPlateforme>(this.api).subscribe({
      next: (v) => this.afficher(v),
      error: (e: HttpErrorResponse) => this.erreur.set(e.error?.message ?? 'Lecture impossible.')
    });
  }

  totalDemandes(): number {
    return (this.vue()?.demandes ?? []).reduce((t, r) => t + r.montant, 0);
  }

  totalDu(): number {
    return (this.vue()?.soldes ?? []).reduce((t, e) => t + e.solde.disponible + e.solde.demande + e.solde.enAttenteLivraison, 0);
  }

  totalCommission(): number {
    return (this.vue()?.soldes ?? []).reduce((t, e) => t + e.solde.commission, 0);
  }

  titreAction(a: Action): string {
    if (a.type === 'rembourser') {
      return `Rembourser ${a.commande.numero} (${a.commande.total} F)`;
    }
    if (a.type === 'rembourserPaiement') {
      return `Rembourser le paiement en double de ${a.paiement.commande} (${a.paiement.montant} F)`;
    }
    return `${a.type === 'payer' ? 'Reversement paye' : 'Refuser la demande'} : ${a.reversement.entreprise} (${a.reversement.montant} F)`;
  }

  ouvrir(a: Action): void {
    this.texte = '';
    this.erreur.set(null);
    this.info.set(null);
    this.action.set(a);
  }

  enregistrerTaux(): void {
    this.executer(this.http.put<VueReversementsPlateforme>(`${this.api}/commission`, { taux: this.taux }), 'Commission enregistree.');
  }

  valider(a: Action): void {
    if (!this.texte.trim()) {
      this.erreur.set(a.type === 'refuser' ? 'Indiquez le motif.' : 'Indiquez la reference.');
      return;
    }
    const corps = a.type === 'refuser' ? { motif: this.texte.trim() } : { reference: this.texte.trim() };
    const url = a.type === 'rembourser' ? `${this.api}/remboursements/${a.commande.id}`
      : a.type === 'rembourserPaiement' ? `${this.api}/paiements/${a.paiement.reference}/rembourser`
      : `${this.api}/${a.reversement.id}/${a.type}`;
    this.executer(this.http.post<VueReversementsPlateforme>(url, corps),
      a.type === 'payer' ? 'Reversement enregistre.' : a.type === 'refuser' ? 'Demande refusee.' : 'Remboursement enregistre.');
  }

  private afficher(v: VueReversementsPlateforme): void {
    this.vue.set(v);
    this.taux = v.tauxCommission;
  }

  private executer(requete: Observable<VueReversementsPlateforme>, message: string): void {
    this.enCours.set(true);
    this.erreur.set(null);
    this.info.set(null);
    requete.subscribe({
      next: (v) => {
        this.afficher(v);
        this.enCours.set(false);
        this.action.set(null);
        this.info.set(message);
      },
      error: (e: HttpErrorResponse) => {
        this.enCours.set(false);
        this.erreur.set(e.error?.message ?? 'Operation impossible.');
      }
    });
  }
}
