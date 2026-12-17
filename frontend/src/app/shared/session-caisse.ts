import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, effect, inject, input, model, output, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Billettage, SessionCaisse } from '../core/models/pdv';
import { OptionsPdvService } from '../core/services/options-pdv.service';
import { PdvService, VentesFinanceesSession } from '../core/services/pdv.service';
import { ChampQuantite } from './champ-quantite';
import { Modale } from './modale';
import { SaisieNombre } from './saisie-nombre';

/** Billets et pieces du franc CFA, de la plus forte valeur a la plus faible (le serveur fait foi). */
export const COUPURES_FCFA = [10000, 5000, 2000, 1000, 500, 250, 200, 100, 50, 25, 10, 5];

/** Billettage saisi, pret a envoyer : une ligne par coupure. */
export function versBillettage(quantites: Record<number, number | null>): Billettage {
  return COUPURES_FCFA.map((valeur) => ({ valeur, quantite: Math.max(0, Math.floor(quantites[valeur] ?? 0)) }));
}

function message(reponse: unknown, defaut: string): string {
  return (reponse as { error?: { message?: string } })?.error?.message ?? defaut;
}

/** Propose le rapport PDF de la session au telechargement. */
export function telechargerRapportSession(service: PdvService, session: SessionCaisse, erreur?: (m: string) => void): void {
  service.rapportSessionPdf(session.id).subscribe({
    next: (reponse) => {
      const url = URL.createObjectURL(reponse.body ?? new Blob());
      const lien = document.createElement('a');
      lien.href = url;
      lien.download = `rapport-caisse-${session.numero}.pdf`;
      document.body.appendChild(lien);
      lien.click();
      lien.remove();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    },
    error: () => erreur?.('Telechargement du rapport impossible.')
  });
}

/**
 * Saisie du billettage : nombre de billets et de pieces de chaque valeur, avec
 * le montant par ligne et le total compte.
 */
@Component({
  selector: 'app-saisie-billettage',
  imports: [SaisieNombre, FormsModule, DecimalPipe, ChampQuantite],
  template: `
    @if (parMontant()) {
      <div class="montant-seul">
        <label for="montant-compte">Montant compte (F)</label>
        <input id="montant-compte" type="number" min="0" step="5" [ngModel]="montant()"
               (ngModelChange)="changerMontant($event)" placeholder="Ex. 150 000" />
      </div>
    } @else {
    <div class="billettage">
      @for (groupe of groupes; track groupe.titre) {
        <section>
          <h3>{{ groupe.titre }}</h3>
          @for (v of groupe.valeurs; track v) {
            <div class="ligne-coupure" [class.saisie]="(quantites()[v] ?? 0) > 0">
              <span class="valeur">{{ v | number: '1.0-0' }} F</span>
              <app-champ-quantite [compact]="true" [valeur]="quantites()[v] ?? null"
                                  (valeurChange)="changer(v, $event)" [libelle]="'Nombre de ' + v + ' F'" />
              <span class="montant">{{ v * (quantites()[v] ?? 0) | number: '1.0-0' }} F</span>
            </div>
          }
        </section>
      }
    </div>
    }
    <div class="total-billettage">
      <span>Total compte</span>
      <strong>{{ total() | number: '1.0-0' }} F</strong>
    </div>
  `,
  styles: `
    .billettage { display: grid; grid-template-columns: 1fr 1fr; gap: 0.9rem; }
    h3 { margin: 0 0 0.35rem; color: var(--couleur-texte-doux); font-size: 0.72rem; letter-spacing: 0.06em; text-transform: uppercase; }
    .ligne-coupure {
      display: grid; grid-template-columns: 74px auto 1fr; align-items: center; gap: 0.5rem;
      padding: 0.2rem 0.35rem; border-radius: 8px;
    }
    .ligne-coupure.saisie { background: color-mix(in srgb, var(--couleur-succes) 8%, #fff); }
    .valeur { font-weight: 700; }
    .montant { color: var(--couleur-texte-doux); font-size: 0.85rem; text-align: right; }
    .total-billettage {
      display: flex; justify-content: space-between; align-items: baseline; margin-top: 0.8rem;
      padding: 0.7rem 0.9rem; border-radius: 10px; background: var(--couleur-fond); font-weight: 600;
    }
    .total-billettage strong { font-size: 1.4rem; }
    @media (max-width: 620px) { .billettage { grid-template-columns: 1fr; } }
    .montant-seul { display: grid; gap: 0.35rem; }
    .montant-seul label { font-weight: 600; }
    .montant-seul input { height: 52px; padding: 0 0.9rem; border: 1px solid var(--couleur-bordure); border-radius: 10px;
      font: inherit; font-size: 1.4rem; font-weight: 700; text-align: right; }
  `
})
export class SaisieBillettage {
  readonly quantites = model<Record<number, number | null>>({});
  /** Reglage de l'administrateur : un seul montant au lieu du detail des coupures. */
  readonly parMontant = input(false);
  readonly montant = model<number | null>(null);
  readonly groupes = [
    { titre: 'Billets', valeurs: COUPURES_FCFA.filter((v) => v >= 1000) },
    { titre: 'Pieces', valeurs: COUPURES_FCFA.filter((v) => v < 1000) }
  ];
  readonly total = computed(() => this.parMontant() ? Math.max(0, this.montant() ?? 0) :
    COUPURES_FCFA.reduce((somme, v) => somme + v * Math.max(0, Math.floor(this.quantites()[v] ?? 0)), 0)
  );

  changerMontant(valeur: number | null): void {
    this.montant.set(valeur === null ? null : Math.max(0, Math.round(valeur) || 0));
  }

  changer(valeur: number, quantite: number | null): void {
    this.quantites.update((q) => ({ ...q, [valeur]: quantite }));
  }
}

/** Ouverture de la session d'une caisse par un gerant : le fond compte par coupure. */
@Component({
  selector: 'app-ouverture-session',
  imports: [Modale, SaisieBillettage],
  template: `
    <app-modale [titre]="'Ouvrir ' + caisseNom()"
                [sousTitre]="parBillettage() ? 'Comptez le fond de caisse, billet par billet' : 'Saisissez le fond de caisse compte'"
                [largeur]="parBillettage() ? '680px' : '460px'" [erreur]="erreur()" (ferme)="ferme.emit()">
      <app-saisie-billettage [(quantites)]="quantites" [parMontant]="!parBillettage()" [(montant)]="montant" />
      <p class="aide">Une fois la session ouverte, tout le personnel affecte a cette caisse peut encaisser.</p>
      <div class="actions-formulaire">
        <button class="bouton secondaire annuler" type="button" (click)="ferme.emit()">Annuler</button>
        <button class="bouton" type="button" [disabled]="envoi()" (click)="ouvrir()">
          {{ envoi() ? 'Ouverture...' : 'Ouvrir la session' }}
        </button>
      </div>
    </app-modale>
  `,
  styles: `.aide { margin: 0.8rem 0 0; color: var(--couleur-texte-doux); font-size: 0.85rem; }`
})
export class OuvertureSession {
  private readonly service = inject(PdvService);
  readonly parBillettage = inject(OptionsPdvService).comptageParBillettage;
  montant: number | null = null;
  readonly caisseId = input.required<number>();
  readonly caisseNom = input('la caisse');
  readonly ferme = output<void>();
  readonly ouverte = output<SessionCaisse>();

  quantites: Record<number, number | null> = {};
  readonly erreur = signal<string | null>(null);
  readonly envoi = signal(false);

  ouvrir(): void {
    this.envoi.set(true);
    this.erreur.set(null);
    this.service.ouvrirSession(this.caisseId(), this.parBillettage() ? versBillettage(this.quantites) : null,
      this.parBillettage() ? null : this.montant ?? 0).subscribe({
      next: (s) => {
        this.envoi.set(false);
        this.ouverte.emit(s);
      },
      error: (e) => {
        this.envoi.set(false);
        this.erreur.set(message(e, 'Ouverture impossible.'));
      }
    });
  }
}

/**
 * Fermeture d'une session par un gerant, sur un seul formulaire : billettage
 * du tiroir face au montant attendu (fond, ventes en especes, entrees et
 * sorties) avec le solde en direct, justification obligatoire d'un ecart non
 * nul et observations. Une fois fermee, le bilan propose le rapport PDF.
 */
@Component({
  selector: 'app-fermeture-session',
  imports: [DecimalPipe, DatePipe, FormsModule, Modale, SaisieBillettage],
  template: `
    <app-modale [titre]="'Fermer ' + session().caisseNom"
                [sousTitre]="'Session ' + session().numero + (resultat() ? ' · fermee' : ' · comptage du tiroir')"
                largeur="940px" [erreur]="erreur()" (ferme)="ferme.emit()">
      @if (resultat(); as s) {
        <div class="bilan-fermeture">
          <span class="coche" aria-hidden="true">✓</span>
          <p>{{ s.caisseNom }} fermee le {{ s.fermeeLe | date: "dd/MM/yyyy 'a' HH:mm" }}</p>
          <dl>
            <div><dt>Ventes</dt><dd>{{ s.nombreVentes }} · {{ s.chiffreAffaires | number: '1.0-0' }} F</dd></div>
            <div><dt>Especes attendues</dt><dd>{{ s.montantTheorique | number: '1.0-0' }} F</dd></div>
            <div><dt>Especes comptees</dt><dd>{{ s.montantCompte | number: '1.0-0' }} F</dd></div>
            <div [class.negatif]="(s.ecart ?? 0) < 0"><dt>Ecart</dt><dd>{{ s.ecart | number: '1.0-0' }} F</dd></div>
          </dl>
          @if (s.recetteAVerser) {
            <p>Recette a verser : <strong>{{ s.recetteAVerser | number: '1.0-0' }} F</strong>. Validez-la dans « Remises et coffre ».</p>
          }
          @if (ventesFinancees(); as vf) {
            @if (vf.comptes.length > 0) {
              <dl class="bilan-associes">
                <div class="titre"><dt>Produits des associes</dt><dd></dd></div>
                @for (c of vf.comptes; track c.compteId) {
                  <div><dt>{{ c.nom }}<small>{{ libelleFinanceurs(c.financeurs) }}</small></dt><dd>{{ c.montant | number: '1.0-0' }} F</dd></div>
                }
                <div><dt>Autres produits</dt><dd>{{ vf.autres | number: '1.0-0' }} F</dd></div>
              </dl>
            }
          }
        </div>
        <div class="actions-formulaire">
          <button class="bouton secondaire info" type="button" (click)="telecharger(s)">⤓ Rapport de caisse (PDF)</button>
          <button class="bouton succes" type="button" (click)="ferme.emit()">Terminer</button>
        </div>
      } @else {
        @if (session().commandesEnCours > 0) {
          <div class="message erreur">
            {{ session().commandesEnCours }} commande(s) en cours non reglee(s) : encaissez-les ou annulez-les
            avant de fermer la caisse.
          </div>
        }
        <div class="comptage">
          <div>
            <p class="consigne">Comptez les especes du tiroir : le solde se met a jour a chaque saisie.</p>
            <app-saisie-billettage [(quantites)]="quantites" [parMontant]="!parBillettage()" [(montant)]="montant" />
          </div>
          <aside class="controle-direct" aria-live="polite">
            <h3>Controle des especes</h3>
            <dl>
              <div><dt>Fond de caisse</dt><dd>{{ session().fondInitial | number: '1.0-0' }} F</dd></div>
              <div><dt>+ Ventes en especes <small>({{ especes()?.nombre ?? 0 }})</small></dt>
                <dd>{{ especes()?.total ?? 0 | number: '1.0-0' }} F</dd></div>
              <div><dt>+ Entrees d'especes</dt><dd>{{ session().entrees | number: '1.0-0' }} F</dd></div>
              <div><dt>− Sorties d'especes</dt><dd>{{ session().sorties | number: '1.0-0' }} F</dd></div>
              <div class="attendu"><dt>= Especes attendues</dt><dd>{{ session().especesAttendues | number: '1.0-0' }} F</dd></div>
              <div class="compte"><dt>Especes comptees</dt><dd>{{ totalCompte() | number: '1.0-0' }} F</dd></div>
              <div class="ecart-direct" [class.juste]="ecartDirect() === 0" [class.manque]="ecartDirect() < 0"
                   [class.surplus]="ecartDirect() > 0">
                <dt>{{ ecartDirect() === 0 ? 'Solde : caisse juste' : ecartDirect() < 0 ? 'Solde : il manque' : 'Solde : excedent' }}</dt>
                <dd>{{ ecartDirect() | number: '1.0-0' }} F</dd>
              </div>
            </dl>
            @if (autresModes().length > 0) {
              <h4>Hors tiroir</h4>
              <dl>
                @for (m of autresModes(); track m.mode) {
                  <div><dt>{{ m.libelle }} <small>({{ m.nombre }})</small></dt><dd>{{ m.total | number: '1.0-0' }} F</dd></div>
                }
              </dl>
            }
            <div class="total-ventes">
              <span>Total des ventes <small>({{ session().nombreVentes }})</small></span>
              <strong>{{ session().chiffreAffaires | number: '1.0-0' }} F</strong>
            </div>
            @if (ventesFinancees(); as vf) {
              @if (vf.comptes.length > 0) {
                <h4>Produits des associes</h4>
                <dl class="ventes-financees">
                  @for (c of vf.comptes; track c.compteId) {
                    <div><dt>{{ c.nom }}<small>{{ libelleFinanceurs(c.financeurs) }}</small></dt><dd>{{ c.montant | number: '1.0-0' }} F</dd></div>
                  }
                  <div class="autres"><dt>Autres produits</dt><dd>{{ vf.autres | number: '1.0-0' }} F</dd></div>
                </dl>
              }
            }

            <div class="champ">
              <label for="justification">Justification de l'ecart{{ ecartDirect() !== 0 ? ' *' : '' }}</label>
              <textarea id="justification" rows="2" maxlength="2000" [(ngModel)]="justification"
                        [class.requise]="ecartDirect() !== 0 && !justification.trim()" [disabled]="ecartDirect() === 0"
                        [placeholder]="ecartDirect() === 0 ? 'Caisse juste : rien a justifier' : 'Ex. erreur de rendu de monnaie, billet refuse...'"></textarea>
            </div>
            <div class="champ">
              <label for="observations">Observations</label>
              <textarea id="observations" rows="2" maxlength="2000" [(ngModel)]="observations"></textarea>
            </div>
          </aside>
        </div>
        <div class="actions-formulaire">
          <button class="bouton secondaire annuler" type="button" (click)="ferme.emit()">Annuler</button>
          <button class="bouton" type="button" [disabled]="!fermable()" (click)="fermer()">
            {{ envoi() ? 'Fermeture...' : 'Fermer la caisse' }}
          </button>
        </div>
      }
    </app-modale>
  `,
  styles: `
    .consigne { margin: 0 0 0.8rem; color: var(--couleur-texte-doux); }
    .comptage { display: grid; grid-template-columns: minmax(0, 1fr) 290px; gap: 1rem; align-items: start; }
    .controle-direct {
      padding: 0.8rem 0.9rem; border: 1px solid var(--couleur-bordure); border-radius: 12px; background: var(--couleur-fond);
    }
    .controle-direct h3 { margin: 0 0 0.5rem; font-size: 0.9rem; }
    .controle-direct h4 { margin: 0.8rem 0 0.3rem; color: var(--couleur-texte-doux); font-size: 0.72rem; text-transform: uppercase; letter-spacing: 0.05em; }
    .controle-direct dl { display: grid; gap: 0.3rem; margin: 0; }
    .controle-direct dl div { display: flex; justify-content: space-between; gap: 0.5rem; font-size: 0.85rem; }
    .controle-direct dt { color: var(--couleur-texte-doux); }
    .controle-direct dt small { font-size: 0.75rem; }
    .controle-direct dd { margin: 0; font-weight: 600; white-space: nowrap; }
    .controle-direct .attendu { padding-top: 0.35rem; border-top: 1px dashed var(--couleur-bordure); }
    .controle-direct .attendu dt, .controle-direct .attendu dd, .controle-direct .compte dd { color: var(--couleur-texte); font-weight: 700; }
    .controle-direct .ecart-direct { margin-top: 0.3rem; padding: 0.45rem 0.55rem; border-radius: 8px; font-size: 0.92rem; }
    .controle-direct .ecart-direct dt, .controle-direct .ecart-direct dd { color: inherit; font-weight: 700; }
    .controle-direct .ecart-direct.juste { background: #e3f6ed; color: #1f9d6b; }
    .controle-direct .ecart-direct.manque { background: #fde8e4; color: #d9452b; }
    .controle-direct .ecart-direct.surplus { background: #fff2df; color: #b8650a; }
    .total-ventes {
      display: flex; justify-content: space-between; align-items: baseline; gap: 0.5rem;
      margin: 0.8rem 0 0.2rem; padding: 0.5rem 0.6rem; border-radius: 8px; background: #eef4ff;
    }
    .total-ventes span { font-size: 0.85rem; font-weight: 600; }
    .total-ventes small { color: var(--couleur-texte-doux); font-weight: 400; }
    .total-ventes strong { font-size: 1.05rem; white-space: nowrap; }
    .ventes-financees dt small, .bilan-associes dt small { display: block; color: var(--couleur-texte-doux); font-size: 0.72rem; }
    .ventes-financees .autres { padding-top: 0.3rem; border-top: 1px dashed var(--couleur-bordure); }
    .controle-direct .ventes-financees + .champ, .controle-direct .total-ventes + .champ { margin-top: 0.8rem; }
    .bilan-associes .titre dt { color: var(--couleur-texte); font-weight: 700; }
    .controle-direct .champ { margin-top: 0.5rem; }
    .champ textarea { width: 100%; background: #fff; }
    .champ textarea.requise { border-color: var(--couleur-danger); }
    .champ textarea:disabled { background: #f3f5f7; }
    @media (max-width: 760px) { .comptage { grid-template-columns: 1fr; } }
    .bilan-fermeture { text-align: center; }
    .bilan-fermeture .coche {
      display: inline-grid; place-items: center; width: 56px; height: 56px; border-radius: 50%;
      background: #e3f6ed; color: #1f9d6b; font-size: 1.8rem; font-weight: 700;
    }
    .bilan-fermeture dl { display: grid; gap: 0.35rem; max-width: 360px; margin: 0.8rem auto 0; text-align: left; }
    .bilan-fermeture .bilan-associes { margin-top: 1rem; padding-top: 0.7rem; border-top: 1px dashed var(--couleur-bordure); }
    .bilan-fermeture dl div { display: flex; justify-content: space-between; }
    .bilan-fermeture dt { color: var(--couleur-texte-doux); }
    .bilan-fermeture dd { margin: 0; font-weight: 700; }
    .bilan-fermeture .negatif dd { color: var(--couleur-danger); }
  `
})
export class FermetureSession {
  private readonly service = inject(PdvService);
  readonly parBillettage = inject(OptionsPdvService).comptageParBillettage;
  montant: number | null = null;
  readonly session = input.required<SessionCaisse>();
  readonly ferme = output<void>();
  readonly fermee = output<SessionCaisse>();

  /** Session fermee, pour le bilan. */
  readonly resultat = signal<SessionCaisse | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly envoi = signal(false);
  quantites: Record<number, number | null> = {};
  justification = '';
  observations = '';

  /** Ventes de la session par compte de produits finances (vide sans compte). */
  readonly ventesFinancees = signal<VentesFinanceesSession | null>(null);

  constructor() {
    // Rechargees a l'ouverture et des que la session change (nouvelle vente pendant le comptage) :
    // le detail retombe toujours sur le total affiche. Sans reponse, la fermeture fonctionne quand meme.
    effect(() => {
      const s = this.session();
      void s.chiffreAffaires;
      untracked(() => this.chargerVentesFinancees(s.id));
    });
  }

  private chargerVentesFinancees(sessionId: number): void {
    this.service.ventesFinancees(sessionId).subscribe({
      next: (v) => this.ventesFinancees.set(v),
      error: () => this.ventesFinancees.set(null)
    });
  }

  /** « Asso ASSO 50 % · Admin 30 % » */
  libelleFinanceurs(financeurs: { nom: string; tauxFinancement: number }[]): string {
    return financeurs.map((f) => `${f.nom} ${Number(f.tauxFinancement).toLocaleString('fr-FR')} %`).join(' · ');
  }

  /** Ventes en especes de la session, et les autres moyens qui ne passent pas par le tiroir. */
  readonly especes = computed(() => this.session().parMode.find((m) => m.mode === 'ESPECES'));
  readonly autresModes = computed(() => this.session().parMode.filter((m) => m.mode !== 'ESPECES'));

  /** Total compte et solde, recalcules a chaque saisie du billettage. */
  totalCompte(): number {
    if (!this.parBillettage()) {
      return Math.max(0, this.montant ?? 0);
    }
    return versBillettage(this.quantites).reduce((somme, c) => somme + c.valeur * c.quantite, 0);
  }

  ecartDirect(): number {
    return this.totalCompte() - this.session().especesAttendues;
  }

  /** Plus de commande a regler, et un ecart non nul justifie. */
  fermable(): boolean {
    return !this.envoi() && this.session().commandesEnCours === 0
      && (this.ecartDirect() === 0 || !!this.justification.trim());
  }

  fermer(): void {
    if (!this.fermable()) {
      return;
    }
    this.envoi.set(true);
    this.erreur.set(null);
    const justification = this.ecartDirect() === 0 ? undefined : this.justification.trim();
    this.service.fermerSession(this.session().id, this.parBillettage() ? versBillettage(this.quantites) : null,
      justification, this.observations.trim() || undefined, this.parBillettage() ? null : this.montant ?? 0).subscribe({
      next: (s) => {
        this.envoi.set(false);
        this.resultat.set(s);
        // Le bilan reprend les ventes telles qu'a la fermeture.
        this.chargerVentesFinancees(s.id);
        this.fermee.emit(s);
      },
      error: (e) => {
        this.envoi.set(false);
        this.erreur.set(message(e, 'Fermeture impossible.'));
      }
    });
  }

  telecharger(s: SessionCaisse): void {
    telechargerRapportSession(this.service, s, (m) => this.erreur.set(m));
  }
}

/** Entree ou sortie d'especes hors vente : apport de monnaie, depense, retrait. */
@Component({
  selector: 'app-mouvement-session',
  imports: [SaisieNombre, DecimalPipe, FormsModule, Modale],
  template: `
    <app-modale titre="Entree ou sortie d'especes" [sousTitre]="session().caisseNom + ' · ' + session().numero"
                largeur="520px" [erreur]="erreur()" (ferme)="ferme.emit()">
      <form (ngSubmit)="enregistrer()">
        <div class="sens" role="radiogroup" aria-label="Sens du mouvement">
          <button type="button" role="radio" class="entree" [class.actif]="type() === 'ENTREE'"
                  [attr.aria-checked]="type() === 'ENTREE'" (click)="type.set('ENTREE')">
            <strong>⬇ Entree</strong><small>Apport de monnaie, remboursement...</small>
          </button>
          <button type="button" role="radio" class="sortie" [class.actif]="type() === 'SORTIE'"
                  [attr.aria-checked]="type() === 'SORTIE'" (click)="type.set('SORTIE')">
            <strong>⬆ Sortie</strong><small>Depense, retrait vers le coffre...</small>
          </button>
        </div>
        <div class="champ">
          <label for="montant-mvt">Montant (F CFA) *</label>
          <input id="montant-mvt" name="montant" type="number" min="1" step="any" class="champ-montant" required
                 [(ngModel)]="montant" />
        </div>
        <div class="champ">
          <label for="motif-mvt">Motif *</label>
          <input id="motif-mvt" name="motif" maxlength="255" required [(ngModel)]="motif"
                 [placeholder]="type() === 'ENTREE' ? 'Ex. monnaie apportee par le gerant' : 'Ex. achat de glace'" />
        </div>
        @if (session().mouvements.length > 0) {
          <ul class="historique">
            @for (m of session().mouvements.slice(-4); track m.id) {
              <li><span [class.sortie]="m.type === 'SORTIE'">{{ m.type === 'ENTREE' ? '+' : '−' }}{{ m.montant | number: '1.0-0' }} F</span>
                {{ m.motif }} <small>· {{ m.auteurNom }}</small></li>
            }
          </ul>
        }
        @if (enAttente().length > 0) {
          <p class="titre-attente">Sorties en attente de validation (encore dans le tiroir)</p>
          <ul class="historique">
            @for (a of enAttente(); track a.id) {
              <li><span class="attente">⏳ {{ a.montant | number: '1.0-0' }} F</span> {{ a.motif }}
                <small>· {{ a.statut === 'ATTENTE_GERANT' ? 'attend le gerant' : 'attend l\'administrateur' }}</small></li>
            }
          </ul>
        }
        @if (demandeEnvoyee(); as d) {
          <div class="message succes">{{ d }}</div>
          <div class="actions-formulaire">
            <button class="bouton" type="button" (click)="terminer()">Fermer</button>
          </div>
        } @else {
          <div class="actions-formulaire">
            <button class="bouton secondaire annuler" type="button" (click)="ferme.emit()">Annuler</button>
            <button class="bouton" type="submit" [disabled]="envoi() || !montant || montant <= 0 || !motif.trim()">
              Enregistrer
            </button>
          </div>
        }
      </form>
    </app-modale>
  `,
  styles: `
    .sens { display: grid; grid-template-columns: 1fr 1fr; gap: 0.6rem; margin-bottom: 0.8rem; }
    .sens button {
      display: flex; flex-direction: column; gap: 0.2rem; padding: 0.75rem; border: 2px solid var(--couleur-bordure);
      border-radius: 12px; background: var(--couleur-surface); font: inherit; text-align: left; cursor: pointer;
    }
    .sens small { color: var(--couleur-texte-doux); }
    .sens .entree.actif { border-color: #1f9d6b; background: #e3f6ed; }
    .sens .sortie.actif { border-color: #e8870e; background: #fff2df; }
    .historique { margin: 0.4rem 0 0; padding-left: 1.1rem; color: var(--couleur-texte-doux); font-size: 0.85rem; }
    .historique span { font-weight: 700; color: #1f9d6b; }
    .historique span.sortie { color: #b8650a; }
    .historique span.attente { color: #9a5b00; }
    .titre-attente { margin: 0.8rem 0 0; font-size: 0.85rem; font-weight: 600; }
  `
})
export class MouvementSession {
  private readonly service = inject(PdvService);
  readonly session = input.required<SessionCaisse>();
  readonly ferme = output<void>();
  readonly enregistre = output<SessionCaisse>();

  readonly type = signal<'ENTREE' | 'SORTIE'>('ENTREE');
  readonly erreur = signal<string | null>(null);
  readonly envoi = signal(false);
  montant: number | null = null;
  motif = '';
  /** Sortie envoyee pour validation : la fenetre reste ouverte pour le dire. */
  readonly demandeEnvoyee = signal<string | null>(null);
  private sessionApres: SessionCaisse | null = null;
  private readonly sessionAffichee = signal<SessionCaisse | null>(null);
  readonly enAttente = computed(() => (this.sessionAffichee() ?? this.session()).sortiesEnAttente ?? []);

  enregistrer(): void {
    if (!this.montant || this.montant <= 0 || !this.motif.trim() || this.demandeEnvoyee()) {
      return;
    }
    this.envoi.set(true);
    this.erreur.set(null);
    const avant = new Set((this.session().sortiesEnAttente ?? []).map((a) => a.id));
    this.service.mouvementCaisse(this.session().id, this.type(), this.montant, this.motif.trim()).subscribe({
      next: (s) => {
        this.envoi.set(false);
        const nouvelle = (s.sortiesEnAttente ?? []).find((a) => !avant.has(a.id));
        if (nouvelle) {
          // Validation des depenses de caisse : rien ne sort du tiroir avant l'administrateur.
          this.sessionApres = s;
          this.sessionAffichee.set(s);
          this.demandeEnvoyee.set(`Sortie ${nouvelle.numero} de ${Math.round(nouvelle.montant).toLocaleString('fr-FR')} F envoyee pour validation `
            + `(${nouvelle.statut === 'ATTENTE_GERANT' ? 'le gerant, puis l\'administrateur' : 'l\'administrateur'}). `
            + `Ne sortez pas les especes avant l'approbation.`);
          return;
        }
        this.enregistre.emit(s);
      },
      error: (e) => {
        this.envoi.set(false);
        this.erreur.set(message(e, 'Enregistrement impossible.'));
      }
    });
  }

  terminer(): void {
    if (this.sessionApres) {
      this.enregistre.emit(this.sessionApres);
    } else {
      this.ferme.emit();
    }
  }
}
