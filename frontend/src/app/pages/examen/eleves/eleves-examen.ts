import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { AuthService } from '../../../core/auth/auth.service';
import { Classe, Eleve, EleveAvecMotDePasse, EleveRequete, Etablissement, ResultatImportEleves } from '../../../core/models/examen';
import { ExamenService, telecharger } from '../../../core/services/examen.service';
import { Modale } from '../../../shared/modale';
import { imprimerDocument } from '../../../shared/ticket-pdv';
import { SelecteurEtablissement } from '../selecteur-etablissement';

/**
 * Eleves d'un etablissement : inscription, classe, tiers-temps, mot de passe
 * provisoire (montre une seule fois, avec le code de l'etablissement a remettre).
 */
@Component({
  selector: 'app-eleves-examen',
  imports: [FormsModule, Modale, SelecteurEtablissement],
  templateUrl: './eleves-examen.html',
  styleUrl: './eleves-examen.scss'
})
export class ElevesExamen {
  readonly service = inject(ExamenService);
  private readonly auth = inject(AuthService);

  readonly etablissement = signal<Etablissement | null>(null);
  readonly eleves = signal<Eleve[]>([]);
  readonly classes = signal<Classe[]>([]);
  readonly classeFiltre = signal<number | null>(null);
  readonly recherche = signal('');
  readonly voirInactifs = signal(false);
  readonly erreur = signal<string | null>(null);
  readonly erreurFormulaire = signal<string | null>(null);
  readonly enCours = signal(false);
  readonly edition = signal<Eleve | 'nouvel' | null>(null);
  readonly acces = signal<EleveAvecMotDePasse | null>(null);
  readonly aReinitialiser = signal<Eleve | null>(null);
  readonly admin = this.auth.aRole('ADMIN');

  f: EleveRequete = this.vide(0);

  // Import Excel
  readonly importOuvert = signal(false);
  readonly importResultat = signal<ResultatImportEleves | null>(null);
  importClasseId: number | null = null;
  importWhatsApp = false;
  importFichier: File | null = null;

  ouvrirImport(): void {
    this.importResultat.set(null);
    this.importFichier = null;
    this.importClasseId = this.classeFiltre();
    this.importWhatsApp = false;
    this.importOuvert.set(true);
  }

  modeleEleves(): void {
    this.service.modeleEleves().subscribe({ next: (b) => telecharger(b, 'modele-eleves.xlsx') });
  }

  choisirFichier(evt: Event): void {
    this.importFichier = (evt.target as HTMLInputElement).files?.[0] ?? null;
  }

  importer(): void {
    const e = this.etablissement();
    if (!e || !this.importFichier) {
      return;
    }
    this.enCours.set(true);
    this.service.importerEleves(e.id, this.importClasseId, this.importWhatsApp, this.importFichier).subscribe({
      next: (r) => {
        this.enCours.set(false);
        this.importResultat.set(r);
        if (r.creees) {
          this.charger();
        }
      },
      error: (err) => {
        this.enCours.set(false);
        this.importResultat.set({ lues: 0, creees: 0, codeEtablissement: '', eleves: [], messages: 0, classesCreees: [],
          erreurs: [{ ligne: 0, message: err?.error?.message ?? 'Import impossible.' }] });
      }
    });
  }

  /** Liste des acces crees (CSV, a ouvrir dans Excel) : a remettre aux eleves. */
  exporterAcces(r: ResultatImportEleves): void {
    const lignes = [['Nom', 'Classe', 'Code etablissement', 'Matricule', 'Mot de passe provisoire'],
      ...r.eleves.map((x) => [x.nom, x.classe ?? '', r.codeEtablissement, x.matricule, x.motDePasse])];
    const csv = '\ufeff' + lignes.map((l) => l.map((v) => `"${String(v).replace(/"/g, '""')}"`).join(';')).join('\r\n');
    telecharger(new Blob([csv], { type: 'text/csv;charset=utf-8' }), 'acces-eleves.csv');
  }

  imprimerTousAcces(r: ResultatImportEleves): void {
    const x = (v: string) => v.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
    const etab = this.etablissement();
    const tete = etab ? `<div class="ecole">${etab.logo ? `<img src="${x(this.service.urlLogo(etab.codePublic))}" alt="">` : ''}${x(etab.nom)}</div>` : '';
    const cartes = r.eleves.map((e) => `<div class="carte">${tete}<h1>${x(e.nom)}${e.classe ? ' · ' + x(e.classe) : ''}</h1>
      <p>Adresse : <b>${x(this.adresseEspace())}</b></p><p>Code etablissement : <b>${x(r.codeEtablissement)}</b></p>
      <p>Matricule : <b>${x(e.matricule)}</b></p><p>Mot de passe provisoire : <b>${x(e.motDePasse)}</b></p>
      <small>A changer a la premiere connexion.</small></div>`).join('');
    imprimerDocument(`<!doctype html><html lang="fr"><head><meta charset="utf-8"><title>Acces des eleves</title>
<style>
  @page { size: A4; margin: 10mm; }
  body { font-family: Arial, sans-serif; display: grid; grid-template-columns: 1fr 1fr; gap: 4mm; }
  .carte { border: 1px dashed #999; padding: 4mm; break-inside: avoid; }
  .ecole { display: flex; align-items: center; gap: 2mm; margin-bottom: 2mm; font-size: 8pt; font-weight: bold; color: #0f4c81; }
  .ecole img { height: 9mm; }
  h1 { margin: 0 0 2mm; font-size: 11pt; } p { margin: 1mm 0; font-size: 9pt; }
  b { font-family: 'Courier New', monospace; } small { color: #555; font-size: 7.5pt; }
</style></head><body>${cartes}</body></html>`);
  }

  /** Chiffres du haut de page. */
  readonly resume = computed(() => {
    const actifs = this.eleves().filter((e) => e.actif);
    return { actifs: actifs.length, jamais: actifs.filter((e) => e.motDePasseAChanger).length,
      tiersTemps: actifs.filter((e) => e.tiersTemps).length, sansClasse: actifs.filter((e) => !e.classeId).length };
  });

  readonly filtres = computed(() => {
    const q = this.recherche().trim().toLowerCase();
    return this.eleves().filter((e) => (this.voirInactifs() || e.actif)
      && (!this.classeFiltre() || e.classeId === this.classeFiltre())
      && (!q || [e.nomComplet, e.matricule, e.telephone, e.nomParent].some((v) => v?.toLowerCase().includes(q))));
  });

  changer(e: Etablissement | null): void {
    this.etablissement.set(e);
    this.classeFiltre.set(null);
    this.eleves.set([]);
    this.classes.set([]);
    if (e) {
      this.charger();
      this.service.structure(e.id).subscribe({ next: (s) => this.classes.set(s.classes.filter((c) => c.actif)) });
    }
  }

  private charger(): void {
    const e = this.etablissement();
    if (!e) {
      return;
    }
    this.service.eleves(e.id).subscribe({
      next: (l) => this.eleves.set(l),
      error: (err) => this.erreur.set(err?.error?.message ?? 'Chargement impossible.')
    });
  }

  nouvel(): void {
    this.f = this.vide(this.etablissement()!.id);
    this.f.classeId = this.classeFiltre();
    this.erreurFormulaire.set(null);
    this.edition.set('nouvel');
  }

  modifier(e: Eleve): void {
    this.f = {
      etablissementId: e.etablissementId, classeId: e.classeId ?? null, matricule: e.matricule, nom: e.nom,
      prenom: e.prenom ?? '', sexe: e.sexe ?? '', dateNaissance: e.dateNaissance ?? null, telephone: e.telephone ?? '',
      email: e.email ?? '', nomParent: e.nomParent ?? '', telephoneParent: e.telephoneParent ?? '', tiersTemps: e.tiersTemps,
      actif: e.actif
    };
    this.erreurFormulaire.set(null);
    this.edition.set(e);
  }

  enregistrer(): void {
    const ed = this.edition();
    if (!ed || this.enCours() || !this.f.nom.trim()) {
      return;
    }
    this.enCours.set(true);
    const fin = () => {
      this.enCours.set(false);
      this.edition.set(null);
      this.charger();
    };
    const echec = (e: { error?: { message?: string } }) => {
      this.enCours.set(false);
      this.erreurFormulaire.set(e?.error?.message ?? 'Enregistrement impossible.');
    };
    if (ed === 'nouvel') {
      this.service.creerEleve(this.f).subscribe({ next: (r) => { fin(); this.acces.set(r); }, error: echec });
    } else {
      this.service.modifierEleve(ed.id, this.f).subscribe({ next: fin, error: echec });
    }
  }

  reinitialiser(): void {
    const e = this.aReinitialiser();
    if (!e) {
      return;
    }
    this.service.reinitialiserMotDePasse(e.id).subscribe({
      next: (r) => {
        this.aReinitialiser.set(null);
        this.acces.set(r);
        this.charger();
      },
      error: (err) => this.erreur.set(err?.error?.message ?? 'Reinitialisation impossible.')
    });
  }

  /** Adresse de l'espace eleve, a donner avec le code. */
  adresseEspace(): string {
    return `${location.origin}/eleve`;
  }

  /** Fiche de connexion a remettre a l'eleve. */
  imprimerAcces(r: EleveAvecMotDePasse): void {
    const e = r.eleve;
    const x = (v: string) => v.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
    imprimerDocument(`<!doctype html><html lang="fr"><head><meta charset="utf-8"><title>Acces ${x(e.matricule)}</title>
<style>
  @page { size: 85mm 60mm; margin: 0; }
  body { margin: 0; width: 85mm; height: 60mm; font-family: Arial, sans-serif; padding: 4mm; box-sizing: border-box;
         border: 1px dashed #999; }
  h1 { margin: 0 0 2mm; font-size: 12pt; } p { margin: 1mm 0; font-size: 9pt; }
  b { font-family: 'Courier New', monospace; font-size: 11pt; letter-spacing: .5mm; }
  small { color: #555; font-size: 7.5pt; }
</style></head><body>
  <h1>${x(e.nomComplet)}</h1>
  <p>Adresse : <b>${x(this.adresseEspace())}</b></p>
  <p>Code etablissement : <b>${x(r.codeEtablissement)}</b></p>
  <p>Matricule : <b>${x(e.matricule)}</b></p>
  <p>Mot de passe provisoire : <b>${x(r.motDePasse)}</b></p>
  <small>A changer a la premiere connexion. Ne le communiquez a personne.</small>
</body></html>`);
  }

  private vide(etablissementId: number): EleveRequete {
    return { etablissementId, classeId: null, matricule: '', nom: '', prenom: '', sexe: '', dateNaissance: null,
      telephone: '', email: '', nomParent: '', telephoneParent: '', tiersTemps: false, actif: true };
  }
}
