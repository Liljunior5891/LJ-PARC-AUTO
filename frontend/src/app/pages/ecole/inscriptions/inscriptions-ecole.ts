import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../../core/auth/auth.service';
import { Inscription, MODES_ECOLE, ModePaiementEcole, PaiementScolarite } from '../../../core/models/ecole';
import { Eleve } from '../../../core/models/examen';
import { EcoleService } from '../../../core/services/ecole.service';
import { ChampMontant } from '../../../shared/champ-montant';
import { imprimerRecu } from '../../../shared/documents-ecole';
import { Modale } from '../../../shared/modale';
import { ChoixEcole, ContexteEcole } from '../contexte-ecole';

/** Inscriptions de l'annee, situation de chaque eleve, encaissements et recus. */
import { IconeTrait } from '../../../shared/icone-trait';

@Component({
  selector: 'app-inscriptions-ecole',
  imports: [IconeTrait, FormsModule, DecimalPipe, DatePipe, Modale, ChampMontant, ChoixEcole],
  templateUrl: './inscriptions-ecole.html',
  styleUrl: '../_ecole.scss'
})
export class InscriptionsEcole {
  private readonly service = inject(EcoleService);
  readonly ctx = inject(ContexteEcole);
  readonly admin = inject(AuthService).aRole('ADMIN');
  readonly modes = MODES_ECOLE;
  readonly libelleMode = (m: string) => MODES_ECOLE.find((x) => x.code === m)?.libelle ?? m;

  readonly liste = signal<Inscription[]>([]);
  readonly recherche = signal('');
  readonly impayes = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly enCours = signal(false);

  readonly filtree = computed(() => {
    const q = this.recherche().trim().toLowerCase();
    return this.liste().filter((i) => (!this.impayes() || i.situation.reste > 0)
      && (!q || i.eleve.toLowerCase().includes(q) || i.matricule.toLowerCase().includes(q) || (i.telephoneParent ?? '').includes(q)));
  });
  readonly totaux = computed(() => {
    const l = this.liste().filter((i) => i.statut === 'ACTIVE');
    return {
      eleves: l.length,
      du: l.reduce((s, i) => s + i.situation.du, 0),
      paye: l.reduce((s, i) => s + i.situation.paye, 0),
      reste: l.reduce((s, i) => s + i.situation.reste, 0),
      retard: l.reduce((s, i) => s + i.situation.enRetard, 0),
      enRetard: l.filter((i) => i.situation.enRetard > 0).length
    };
  });

  // --- nouvelle inscription
  readonly formulaireOuvert = signal(false);
  readonly erreurFormulaire = signal<string | null>(null);
  readonly anciens = signal<Eleve[]>([]);
  formulaire = this.vide();
  readonly creee = signal<Inscription | null>(null);

  // --- fiche
  readonly fiche = signal<Inscription | null>(null);
  readonly paiements = signal<PaiementScolarite[]>([]);
  readonly erreurFiche = signal<string | null>(null);
  paiement = { montant: null as number | null, mode: 'ESPECES' as ModePaiementEcole, reference: '', payeur: '', datePaiement: new Date().toISOString().slice(0, 10) };
  modification = { classeId: 0, redoublant: false, remise: 0 as number | null, motifRemise: '', statut: 'ACTIVE' };

  charger(): void {
    const annee = this.ctx.anneeId();
    if (!annee) {
      this.liste.set([]);
      return;
    }
    this.service.inscriptions({ anneeId: annee, classeId: this.ctx.classeId() }).subscribe({
      next: (l) => this.liste.set(l),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Chargement impossible.')
    });
  }

  private vide() {
    return { existant: false, eleveId: null as number | null, nom: '', prenom: '', sexe: '', dateNaissance: '', nomParent: '', telephoneParent: '',
      matricule: '', classeId: null as number | null, redoublant: false, remise: null as number | null, motifRemise: '' };
  }

  ouvrirInscription(): void {
    this.formulaire = this.vide();
    this.formulaire.classeId = this.ctx.classeId() ?? this.ctx.classes()[0]?.id ?? null;
    this.erreurFormulaire.set(null);
    this.creee.set(null);
    this.formulaireOuvert.set(true);
    const etab = this.ctx.etablissement();
    if (etab) {
      // Eleves deja connus (annee precedente, Nova Examen) qui ne sont pas encore inscrits cette annee.
      this.service.eleves(etab.id).subscribe((l) => {
        const inscrits = new Set(this.liste().map((i) => i.eleveId));
        this.anciens.set(l.filter((e) => !inscrits.has(e.id)));
      });
    }
  }

  inscrire(): void {
    const f = this.formulaire;
    this.enCours.set(true);
    this.erreurFormulaire.set(null);
    const corps = {
      classeId: f.classeId, redoublant: f.redoublant, remise: f.remise ?? 0, motifRemise: f.motifRemise || null,
      eleveId: f.existant ? f.eleveId : null,
      nouvelEleve: f.existant ? null : { nom: f.nom, prenom: f.prenom || null, sexe: f.sexe || null, dateNaissance: f.dateNaissance || null,
        nomParent: f.nomParent || null, telephoneParent: f.telephoneParent || null, matricule: f.matricule || null }
    };
    this.service.inscrire(corps).subscribe({
      next: (i) => {
        this.enCours.set(false);
        this.creee.set(i);
        this.charger();
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreurFormulaire.set(e?.error?.message ?? 'Inscription impossible.');
      }
    });
  }

  nouvelleSaisie(): void {
    const classe = this.formulaire.classeId;
    this.formulaire = this.vide();
    this.formulaire.classeId = classe;
    this.creee.set(null);
  }

  ouvrirFiche(i: Inscription): void {
    this.fiche.set(i);
    this.erreurFiche.set(null);
    this.paiement = { montant: null, mode: 'ESPECES', reference: '', payeur: i.nomParent ?? '', datePaiement: new Date().toISOString().slice(0, 10) };
    this.modification = { classeId: i.classeId, redoublant: i.redoublant, remise: i.remise, motifRemise: i.motifRemise ?? '', statut: i.statut };
    this.service.paiementsDe(i.id).subscribe((p) => this.paiements.set(p));
  }

  private rafraichirFiche(id: number): void {
    this.service.inscription(id).subscribe((i) => this.fiche.set(i));
    this.service.paiementsDe(id).subscribe((p) => this.paiements.set(p));
    this.charger();
  }

  encaisser(): void {
    const i = this.fiche();
    if (!i || !this.paiement.montant) {
      return;
    }
    this.enCours.set(true);
    this.erreurFiche.set(null);
    this.service.encaisser({ inscriptionId: i.id, montant: this.paiement.montant, mode: this.paiement.mode, reference: this.paiement.reference || null,
      payeur: this.paiement.payeur || null, datePaiement: this.paiement.datePaiement }).subscribe({
      next: (p) => {
        this.enCours.set(false);
        this.paiement.montant = null;
        this.paiement.reference = '';
        this.rafraichirFiche(i.id);
        this.service.inscription(i.id).subscribe((maj) => imprimerRecu(p, maj, this.ctx.etablissement()?.nom ?? null));
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreurFiche.set(e?.error?.message ?? 'Encaissement impossible.');
      }
    });
  }

  imprimer(p: PaiementScolarite): void {
    imprimerRecu(p, this.fiche(), this.ctx.etablissement()?.nom ?? null);
  }

  annulerPaiement(p: PaiementScolarite): void {
    const motif = window.prompt(`Annuler le reçu ${p.numero} ? Indiquez le motif :`);
    if (!motif) {
      return;
    }
    this.service.annulerPaiement(p.id, motif).subscribe({
      next: () => this.rafraichirFiche(p.inscriptionId),
      error: (e) => this.erreurFiche.set(e?.error?.message ?? 'Annulation impossible.')
    });
  }

  enregistrerModification(): void {
    const i = this.fiche();
    if (!i) {
      return;
    }
    const m = this.modification;
    this.service.modifierInscription(i.id, { classeId: m.classeId, redoublant: m.redoublant, remise: m.remise ?? 0,
      motifRemise: m.motifRemise || null, statut: m.statut }).subscribe({
      next: (maj) => {
        this.fiche.set(maj);
        this.succes.set('Inscription mise à jour.');
        this.charger();
      },
      error: (e) => this.erreurFiche.set(e?.error?.message ?? 'Modification impossible.')
    });
  }

  annulerInscription(): void {
    const i = this.fiche();
    if (!i || !window.confirm(`Supprimer l'inscription de ${i.eleve} (erreur de saisie) ?`)) {
      return;
    }
    this.service.annulerInscription(i.id).subscribe({
      next: () => {
        this.fiche.set(null);
        this.charger();
      },
      error: (e) => this.erreurFiche.set(e?.error?.message ?? 'Suppression impossible.')
    });
  }

  relancer(): void {
    const annee = this.ctx.anneeId();
    if (!annee) {
      return;
    }
    this.service.relancer(annee, this.ctx.classeId()).subscribe({
      next: (r) => this.succes.set(r.envoyes ? `${r.envoyes} rappel(s) envoyé(s) par WhatsApp aux parents.` : 'Aucun parent à relancer (pas de retard ou pas de téléphone).'),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Relance impossible.')
    });
  }
}
