import { Component, computed, inject, signal, viewChild } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable } from 'rxjs';
import { AnneeScolaire, Classe, Decoupage, Etablissement, Filiere, Matiere, Periode, StructureEtablissement } from '../../../core/models/examen';
import { ExamenService } from '../../../core/services/examen.service';
import { Modale } from '../../../shared/modale';
import { SelecteurEtablissement } from '../selecteur-etablissement';
import { SaisieNombre } from '../../../shared/saisie-nombre';

type Onglet = 'annees' | 'classes' | 'matieres' | 'filieres';

/** Ce que la fenetre d'edition est en train de modifier. */
type Edition =
  | { quoi: 'etablissement'; id: number | null }
  | { quoi: 'annee'; id: number | null }
  | { quoi: 'periode'; id: number }
  | { quoi: 'filiere'; id: number | null }
  | { quoi: 'classe'; id: number | null }
  | { quoi: 'matiere'; id: number | null }
  | { quoi: 'coefficients'; id: number };

/**
 * Structure de l'institution, etablissement par etablissement : annees
 * scolaires et leurs trimestres ou semestres, filieres, classes et matieres.
 */
@Component({
  selector: 'app-structure-examen',
  imports: [SaisieNombre, FormsModule, Modale, SelecteurEtablissement],
  templateUrl: './structure-examen.html',
  styleUrl: './structure-examen.scss'
})
export class StructureExamen {
  readonly service = inject(ExamenService);
  private readonly selecteur = viewChild(SelecteurEtablissement);

  readonly etablissement = signal<Etablissement | null>(null);
  readonly structure = signal<StructureEtablissement | null>(null);
  readonly aucunEtablissement = signal(false);
  readonly onglet = signal<Onglet>('annees');
  readonly erreur = signal<string | null>(null);
  readonly erreurFormulaire = signal<string | null>(null);
  readonly enCours = signal(false);
  readonly edition = signal<Edition | null>(null);
  /** Change apres un envoi de logo, pour que le navigateur recharge l'image. */
  readonly versionLogo = signal('');
  /** Coefficients saisis pour la classe en cours : vide = celui de l'etablissement. */
  coefs: Record<number, number | null> = {};

  /** Champs de la fenetre d'edition, communs a toutes les fiches. */
  f: {
    nom: string; adresse: string; telephone: string; actif: boolean;
    libelle: string; debut: string; fin: string; decoupage: Decoupage; courante: boolean;
    anneeId: number | null; filiereId: number | null; niveau: string; code: string; coefficient: number;
  } = this.vide();

  readonly anneeCourante = computed(() => this.structure()?.annees.find((a) => a.courante) ?? this.structure()?.annees[0] ?? null);

  changer(e: Etablissement | null): void {
    this.etablissement.set(e);
    this.aucunEtablissement.set(!e);
    this.structure.set(null);
    if (e) {
      this.charger();
    }
  }

  private charger(): void {
    const e = this.etablissement();
    if (!e) {
      return;
    }
    this.service.structure(e.id).subscribe({
      next: (s) => this.structure.set(s),
      error: (err) => this.erreur.set(err?.error?.message ?? 'Chargement impossible.')
    });
  }

  // ------------------------------------------------------------ ouverture des fenetres

  nouvelEtablissement(): void {
    this.ouvrir({ quoi: 'etablissement', id: null });
  }

  modifierEtablissement(): void {
    const e = this.etablissement();
    if (e) {
      this.ouvrir({ quoi: 'etablissement', id: e.id }, { nom: e.nom, adresse: e.adresse ?? '', telephone: e.telephone ?? '', actif: e.actif });
    }
  }

  nouvelleAnnee(): void {
    const an = new Date().getMonth() >= 6 ? new Date().getFullYear() : new Date().getFullYear() - 1;
    this.ouvrir({ quoi: 'annee', id: null }, {
      libelle: `${an}-${an + 1}`, debut: `${an}-09-15`, fin: `${an + 1}-07-15`, decoupage: 'TRIMESTRE',
      courante: !this.structure()?.annees.length
    });
  }

  modifierAnnee(a: AnneeScolaire): void {
    this.ouvrir({ quoi: 'annee', id: a.id }, { libelle: a.libelle, debut: a.debut, fin: a.fin, decoupage: a.decoupage, courante: a.courante });
  }

  modifierPeriode(p: Periode): void {
    this.ouvrir({ quoi: 'periode', id: p.id }, { libelle: p.libelle, debut: p.debut, fin: p.fin });
  }

  nouvelleFiliere(): void {
    this.ouvrir({ quoi: 'filiere', id: null });
  }

  modifierFiliere(x: Filiere): void {
    this.ouvrir({ quoi: 'filiere', id: x.id }, { nom: x.nom });
  }

  nouvelleClasse(): void {
    this.ouvrir({ quoi: 'classe', id: null }, { anneeId: this.anneeCourante()?.id ?? null });
  }

  modifierClasse(c: Classe): void {
    this.ouvrir({ quoi: 'classe', id: c.id }, { nom: c.nom, anneeId: c.anneeId, filiereId: c.filiereId ?? null, niveau: c.niveau ?? '', actif: c.actif });
  }

  nouvelleMatiere(): void {
    this.ouvrir({ quoi: 'matiere', id: null });
  }

  modifierMatiere(m: Matiere): void {
    this.ouvrir({ quoi: 'matiere', id: m.id }, { nom: m.nom, code: m.code ?? '', coefficient: m.coefficient, actif: m.actif });
  }

  modifierCoefficients(c: Classe): void {
    this.coefs = { ...c.coefficients };
    this.ouvrir({ quoi: 'coefficients', id: c.id }, { nom: c.nom });
  }

  /** Nombre de matieres dont la classe a son propre coefficient. */
  nbCoefficients(c: Classe): number {
    return Object.keys(c.coefficients ?? {}).length;
  }

  /** Le logo est envoye des sa selection. */
  choisirLogo(evenement: Event): void {
    const champ = evenement.target as HTMLInputElement;
    const fichier = champ.files?.[0];
    const e = this.etablissement();
    champ.value = '';
    if (!fichier || !e) {
      return;
    }
    this.erreur.set(null);
    this.service.televerserLogo(e.id, fichier).subscribe({
      next: (maj) => this.majLogo(maj),
      error: (err) => this.erreur.set(err?.error?.message ?? 'Envoi du logo impossible.')
    });
  }

  retirerLogo(): void {
    const e = this.etablissement();
    if (e) {
      this.service.supprimerLogo(e.id).subscribe({
        next: (maj) => this.majLogo(maj),
        error: (err) => this.erreur.set(err?.error?.message ?? 'Retrait du logo impossible.')
      });
    }
  }

  private majLogo(maj: Etablissement): void {
    this.etablissement.set(maj);
    this.versionLogo.set(String(Date.now()));
  }

  private ouvrir(e: Edition, valeurs: Partial<StructureExamen['f']> = {}): void {
    this.f = { ...this.vide(), ...valeurs };
    this.erreurFormulaire.set(null);
    this.edition.set(e);
  }

  titreEdition(e: Edition): string {
    const nouveau = 'id' in e && e.id === null;
    const noms: Record<Edition['quoi'], string> = {
      etablissement: 'etablissement', annee: 'annee scolaire', periode: 'periode', filiere: 'filiere', classe: 'classe', matiere: 'matiere',
      coefficients: 'coefficients de ' + this.f.nom
    };
    return (nouveau ? 'Nouvel(le) ' : 'Modifier : ') + noms[e.quoi];
  }

  // ------------------------------------------------------------ enregistrement

  enregistrer(): void {
    const e = this.edition();
    const etab = this.etablissement();
    if (!e || this.enCours()) {
      return;
    }
    const f = this.f;
    let appel: Observable<unknown>;
    switch (e.quoi) {
      case 'etablissement':
        appel = this.service.enregistrerEtablissement(e.id, { nom: f.nom, adresse: f.adresse, telephone: f.telephone, actif: f.actif });
        break;
      case 'annee':
        appel = this.service.enregistrerAnnee(e.id, { etablissementId: etab!.id, libelle: f.libelle, debut: f.debut, fin: f.fin,
          decoupage: f.decoupage, courante: f.courante });
        break;
      case 'periode':
        appel = this.service.modifierPeriode(e.id, { libelle: f.libelle, debut: f.debut, fin: f.fin });
        break;
      case 'filiere':
        appel = this.service.enregistrerFiliere(e.id, { etablissementId: etab!.id, nom: f.nom });
        break;
      case 'classe':
        if (!f.anneeId) {
          this.erreurFormulaire.set('Choisissez l\'annee scolaire de la classe.');
          return;
        }
        appel = this.service.enregistrerClasse(e.id, { etablissementId: etab!.id, anneeId: f.anneeId, filiereId: f.filiereId,
          nom: f.nom, niveau: f.niveau, actif: f.actif });
        break;
      case 'matiere':
        appel = this.service.enregistrerMatiere(e.id, { etablissementId: etab!.id, nom: f.nom, code: f.code,
          coefficient: Number(f.coefficient) || 1, actif: f.actif });
        break;
      case 'coefficients': {
        const propres: Record<number, number> = {};
        for (const [id, v] of Object.entries(this.coefs)) {
          if (v !== null && v !== undefined && String(v) !== '') {
            propres[Number(id)] = Number(v);
          }
        }
        appel = this.service.modifierCoefficients(e.id, propres);
        break;
      }
    }
    this.enCours.set(true);
    appel.subscribe({
      next: (r) => {
        this.enCours.set(false);
        this.edition.set(null);
        if (e.quoi === 'etablissement') {
          if (e.id === null) {
            this.service.choisirEtablissement((r as Etablissement).id);
          }
          this.selecteur()?.recharger();
        } else {
          this.charger();
        }
      },
      error: (err) => {
        this.enCours.set(false);
        this.erreurFormulaire.set(err?.error?.message ?? 'Enregistrement impossible.');
      }
    });
  }

  nomAnnee(id: number): string {
    return this.structure()?.annees.find((a) => a.id === id)?.libelle ?? '';
  }

  private vide(): StructureExamen['f'] {
    return { nom: '', adresse: '', telephone: '', actif: true, libelle: '', debut: '', fin: '', decoupage: 'TRIMESTRE',
      courante: false, anneeId: null, filiereId: null, niveau: '', code: '', coefficient: 1 };
  }
}
