import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Emprunt, Livre } from '../../../core/models/ecole';
import { EcoleService } from '../../../core/services/ecole.service';
import { normaliserBadge } from '../../../shared/code-barres';
import { IconeTrait } from '../../../shared/icone-trait';
import { LecteurCamera } from '../../../shared/lecteur-camera';
import { Modale } from '../../../shared/modale';
import { Onglet, OngletsInclines } from '../../../shared/onglets-inclines';
import { ChoixEcole, ContexteEcole } from '../contexte-ecole';

/** Duree d'un pret proposee par defaut. */
const JOURS_DE_PRET = 14;

/** Bibliotheque : catalogue, prets en cours et historique. */
@Component({
  selector: 'app-bibliotheque-ecole',
  imports: [FormsModule, DatePipe, IconeTrait, LecteurCamera, Modale, OngletsInclines, ChoixEcole],
  templateUrl: './bibliotheque-ecole.html',
  styleUrl: '../_ecole.scss'
})
export class BibliothequeEcole {
  private readonly service = inject(EcoleService);
  readonly ctx = inject(ContexteEcole);
  readonly aujourdhui = new Date().toLocaleDateString('sv-SE');

  readonly livres = signal<Livre[]>([]);
  readonly enCours = signal<Emprunt[]>([]);
  private readonly tous = signal<Emprunt[]>([]);
  readonly onglet = signal('livres');
  readonly recherche = signal('');
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly erreurFormulaire = signal<string | null>(null);

  readonly exemplaires = computed(() => this.livres().reduce((s, l) => s + l.exemplaires, 0));
  readonly enRetard = computed(() => this.enCours().filter((p) => p.enRetard).length);
  readonly pretables = computed(() => this.livres().filter((l) => l.actif && l.disponibles > 0));
  readonly onglets = computed<Onglet[]>(() => [
    { id: 'livres', libelle: 'Livres' }, { id: 'cours', libelle: 'Prêts en cours', compteur: this.enCours().length }, { id: 'historique', libelle: 'Historique' }
  ]);
  readonly livresFiltres = computed(() => this.livres().filter((l) => this.trouve(l.titre, l.auteur, l.reference, l.rayon)));
  readonly pretsFiltres = computed(() => (this.onglet() === 'cours' ? this.enCours() : this.tous())
    .filter((p) => this.trouve(p.titre, p.reference, p.eleve, p.matricule)));

  readonly livreOuvert = signal(false);
  readonly fiche = signal<Livre | null>(null);
  livre = this.livreVide();
  readonly pretOuvert = signal(false);
  pret = { livreId: null as number | null, matricule: '', retourPrevu: '' };

  private trouve(...champs: (string | null)[]): boolean {
    const q = this.recherche().trim().toLowerCase();
    return !q || champs.some((c) => c?.toLowerCase().includes(q));
  }

  private livreVide() {
    return { titre: '', auteur: '', reference: '', rayon: '', exemplaires: 1 as number | null, actif: true };
  }

  charger(): void {
    const e = this.ctx.etablissement();
    if (!e) {
      this.livres.set([]);
      this.enCours.set([]);
      this.tous.set([]);
      return;
    }
    const erreur = (x: { error?: { message?: string } }) => this.erreur.set(x?.error?.message ?? 'Chargement impossible.');
    this.service.livres(e.id).subscribe({ next: (l) => this.livres.set(l), error: erreur });
    this.service.emprunts(e.id, true).subscribe({ next: (l) => this.enCours.set(l), error: erreur });
    if (this.onglet() === 'historique') {
      this.service.emprunts(e.id, false).subscribe({ next: (l) => this.tous.set(l), error: erreur });
    }
  }

  ouvrir(onglet: string): void {
    this.onglet.set(onglet);
    this.recherche.set('');
    this.charger();
  }

  ouvrirLivre(l: Livre | null): void {
    this.fiche.set(l);
    this.erreurFormulaire.set(null);
    this.livre = l ? { titre: l.titre, auteur: l.auteur ?? '', reference: l.reference ?? '', rayon: l.rayon ?? '', exemplaires: l.exemplaires, actif: l.actif } : this.livreVide();
    this.livreOuvert.set(true);
  }

  enregistrerLivre(): void {
    this.service.enregistrerLivre(this.fiche()?.id ?? null, { etablissementId: this.ctx.etablissement()!.id, ...this.livre }).subscribe({
      next: () => {
        this.livreOuvert.set(false);
        this.charger();
      },
      error: (e) => this.erreurFormulaire.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  ouvrirPret(l: Livre | null): void {
    const retour = new Date();
    retour.setDate(retour.getDate() + JOURS_DE_PRET);
    this.pret = { livreId: l?.id ?? null, matricule: '', retourPrevu: retour.toLocaleDateString('sv-SE') };
    this.erreurFormulaire.set(null);
    this.pretOuvert.set(true);
  }

  lireBadge(code: string): void {
    this.pret.matricule = normaliserBadge(code);
  }

  preter(): void {
    this.service.preter({ livreId: this.pret.livreId!, matricule: normaliserBadge(this.pret.matricule), retourPrevu: this.pret.retourPrevu }).subscribe({
      next: () => {
        this.pretOuvert.set(false);
        this.charger();
      },
      error: (e) => this.erreurFormulaire.set(e?.error?.message ?? 'Prêt impossible.')
    });
  }

  rendre(p: Emprunt, perdu: boolean): void {
    if (perdu && !window.confirm(`Déclarer « ${p.titre} » perdu par ${p.eleve} ? L'exemplaire est retiré du catalogue.`)) {
      return;
    }
    this.service.rendre(p.id, perdu).subscribe({
      next: () => this.charger(),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Enregistrement impossible.')
    });
  }

  rappeler(): void {
    this.service.rappelerLivres(this.ctx.etablissement()!.id).subscribe({
      next: (r) => this.succes.set(r.envoyes ? `${r.envoyes} rappel(s) envoyé(s) par WhatsApp.` : 'Aucun rappel envoyé : pas de téléphone de parent.'),
      error: (e) => this.erreur.set(e?.error?.message ?? 'Envoi impossible.')
    });
  }
}
