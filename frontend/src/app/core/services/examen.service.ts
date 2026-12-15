import { CodesHorsLigne, ExamenKit, ResultatImportCopie } from '../models/examen';
import { HttpClient } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  AnneeScolaire,
  Classe,
  CompteLibre,
  Cours,
  Decoupage,
  Eleve,
  EleveAvecMotDePasse,
  EleveRequete,
  Etablissement,
  ExamenDetail,
  ExamenRequete,
  ExamenResume,
  Filiere,
  IncidentCopie,
  Matiere,
  Periode,
  Prof,
  QuestionExamen,
  QuestionRequete,
  StatutExamen,
  StructureEtablissement,
  SuiviExamen,
  EntreeSalle,
  FicheCorrection,
  ListeCorrection,
  PhotoCopie,
  SaisieCorrection,
  StatistiquesExamen,
  TableauProf,
  BulletinClasse,
  CertificatVue,
  ResultatImportEleves,
  ResultatImportQuestions,
  ListeInscriptions,
  SuggestionIa
} from '../models/examen';

const CLE_ETABLISSEMENT = 'nova.examen.etablissement';

/** Nova Examen, cote administrateur, prof, surveillant et correcteur. */
@Injectable({ providedIn: 'root' })
export class ExamenService {
  private readonly http = inject(HttpClient);
  private readonly base = `${environment.apiUrl}/examen`;

  /** Etablissement choisi dans les ecrans du module, garde d'une visite a l'autre. */
  readonly etablissementCourant = signal<number | null>(Number(localStorage.getItem(CLE_ETABLISSEMENT)) || null);

  choisirEtablissement(id: number | null): void {
    this.etablissementCourant.set(id);
    if (id) {
      localStorage.setItem(CLE_ETABLISSEMENT, String(id));
    } else {
      localStorage.removeItem(CLE_ETABLISSEMENT);
    }
  }

  // ------------------------------------------------------------ structure

  etablissements(): Observable<Etablissement[]> {
    return this.http.get<Etablissement[]>(`${this.base}/etablissements`);
  }

  structure(etablissementId: number): Observable<StructureEtablissement> {
    return this.http.get<StructureEtablissement>(`${this.base}/etablissements/${etablissementId}/structure`);
  }

  enregistrerEtablissement(id: number | null, r: { nom: string; adresse: string; telephone: string; actif: boolean }): Observable<Etablissement> {
    return id ? this.http.put<Etablissement>(`${this.base}/etablissements/${id}`, r)
      : this.http.post<Etablissement>(`${this.base}/etablissements`, r);
  }

  enregistrerAnnee(id: number | null, r: { etablissementId: number; libelle: string; debut: string; fin: string;
    decoupage: Decoupage; courante: boolean }): Observable<AnneeScolaire> {
    return id ? this.http.put<AnneeScolaire>(`${this.base}/annees/${id}`, r)
      : this.http.post<AnneeScolaire>(`${this.base}/annees`, r);
  }

  televerserLogo(id: number, fichier: File): Observable<Etablissement> {
    const corps = new FormData();
    corps.append('fichier', fichier);
    return this.http.post<Etablissement>(`${this.base}/etablissements/${id}/logo`, corps);
  }

  supprimerLogo(id: number): Observable<Etablissement> {
    return this.http.delete<Etablissement>(`${this.base}/etablissements/${id}/logo`);
  }

  /** Adresse publique du logo (celle de l'espace eleve) ; `v` contourne le cache apres un changement. */
  urlLogo(codePublic: string, v = ''): string {
    return `${environment.apiUrl}/public/examen/etablissements/${codePublic}/logo${v ? '?v=' + v : ''}`;
  }

  modifierCoefficients(classeId: number, coefficients: Record<number, number>): Observable<Classe> {
    return this.http.put<Classe>(`${this.base}/classes/${classeId}/coefficients`, coefficients);
  }

  modifierPeriode(id: number, r: { libelle: string; debut: string; fin: string }): Observable<Periode> {
    return this.http.put<Periode>(`${this.base}/periodes/${id}`, r);
  }

  enregistrerFiliere(id: number | null, r: { etablissementId: number; nom: string }): Observable<Filiere> {
    return id ? this.http.put<Filiere>(`${this.base}/filieres/${id}`, r) : this.http.post<Filiere>(`${this.base}/filieres`, r);
  }

  enregistrerClasse(id: number | null, r: { etablissementId: number; anneeId: number; filiereId: number | null; nom: string;
    niveau: string; actif: boolean }): Observable<Classe> {
    return id ? this.http.put<Classe>(`${this.base}/classes/${id}`, r) : this.http.post<Classe>(`${this.base}/classes`, r);
  }

  enregistrerMatiere(id: number | null, r: { etablissementId: number; nom: string; code: string; coefficient: number;
    actif: boolean }): Observable<Matiere> {
    return id ? this.http.put<Matiere>(`${this.base}/matieres/${id}`, r) : this.http.post<Matiere>(`${this.base}/matieres`, r);
  }

  // ------------------------------------------------------------ profs et eleves

  profs(): Observable<Prof[]> {
    return this.http.get<Prof[]>(`${this.base}/profs`);
  }

  comptesLibres(): Observable<CompteLibre[]> {
    return this.http.get<CompteLibre[]>(`${this.base}/profs/comptes-libres`);
  }

  creerProf(r: { utilisateurId: number | null; email: string; nom: string; prenom: string; telephone: string;
    motDePasse: string; domaine: string; cours: Cours[] }): Observable<Prof> {
    return this.http.post<Prof>(`${this.base}/profs`, r);
  }

  modifierProf(id: number, r: { domaine: string; actif: boolean; cours: Cours[] }): Observable<Prof> {
    return this.http.put<Prof>(`${this.base}/profs/${id}`, r);
  }

  eleves(etablissementId: number, classeId?: number | null): Observable<Eleve[]> {
    const params: Record<string, string> = { etablissementId: String(etablissementId) };
    if (classeId) {
      params['classeId'] = String(classeId);
    }
    return this.http.get<Eleve[]>(`${this.base}/eleves`, { params });
  }

  creerEleve(r: EleveRequete): Observable<EleveAvecMotDePasse> {
    return this.http.post<EleveAvecMotDePasse>(`${this.base}/eleves`, r);
  }

  modifierEleve(id: number, r: EleveRequete): Observable<Eleve> {
    return this.http.put<Eleve>(`${this.base}/eleves/${id}`, r);
  }

  reinitialiserMotDePasse(id: number): Observable<EleveAvecMotDePasse> {
    return this.http.post<EleveAvecMotDePasse>(`${this.base}/eleves/${id}/mot-de-passe`, {});
  }

  // ------------------------------------------------------------ examens

  examens(etablissementId: number): Observable<ExamenResume[]> {
    return this.http.get<ExamenResume[]>(`${this.base}/examens`, { params: { etablissementId: String(etablissementId) } });
  }

  examen(id: number): Observable<ExamenDetail> {
    return this.http.get<ExamenDetail>(`${this.base}/examens/${id}`);
  }

  codeAcces(): Observable<{ code: string }> {
    return this.http.get<{ code: string }>(`${this.base}/examens/code-acces`);
  }

  enregistrerExamen(id: number | null, r: ExamenRequete): Observable<ExamenDetail> {
    return id ? this.http.put<ExamenDetail>(`${this.base}/examens/${id}`, r)
      : this.http.post<ExamenDetail>(`${this.base}/examens`, r);
  }

  supprimerExamen(id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/examens/${id}`);
  }

  changerStatut(id: number, statut: StatutExamen): Observable<ExamenDetail> {
    return this.http.post<ExamenDetail>(`${this.base}/examens/${id}/statut`, {}, { params: { statut } });
  }

  enregistrerQuestion(examenId: number, id: number | null, r: QuestionRequete): Observable<QuestionExamen> {
    return id ? this.http.put<QuestionExamen>(`${this.base}/examens/${examenId}/questions/${id}`, r)
      : this.http.post<QuestionExamen>(`${this.base}/examens/${examenId}/questions`, r);
  }

  supprimerQuestion(examenId: number, id: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/examens/${examenId}/questions/${id}`);
  }

  reordonner(examenId: number, ordre: number[]): Observable<QuestionExamen[]> {
    return this.http.put<QuestionExamen[]>(`${this.base}/examens/${examenId}/questions/ordre`, ordre);
  }

  joindreMedia(examenId: number, id: number, fichier: File): Observable<QuestionExamen> {
    const donnees = new FormData();
    donnees.append('fichier', fichier);
    return this.http.post<QuestionExamen>(`${this.base}/examens/${examenId}/questions/${id}/media`, donnees);
  }

  retirerMedia(examenId: number, id: number): Observable<QuestionExamen> {
    return this.http.delete<QuestionExamen>(`${this.base}/examens/${examenId}/questions/${id}/media`);
  }

  media(examenId: number, id: number): Observable<Blob> {
    return this.http.get(`${this.base}/examens/${examenId}/questions/${id}/media`, { responseType: 'blob' });
  }

  // ------------------------------------------------------------ suivi des copies

  suivi(examenId: number): Observable<SuiviExamen> {
    return this.http.get<SuiviExamen>(`${this.base}/examens/${examenId}/suivi`);
  }

  incidents(copieId: number): Observable<IncidentCopie[]> {
    return this.http.get<IncidentCopie[]>(`${this.base}/copies/${copieId}/incidents`);
  }

  debloquer(copieId: number): Observable<void> {
    return this.http.post<void>(`${this.base}/copies/${copieId}/deblocage`, {});
  }

  ajouterTemps(copieId: number, minutes: number): Observable<void> {
    return this.http.post<void>(`${this.base}/copies/${copieId}/temps`, {}, { params: { minutes: String(minutes) } });
  }

  remettre(copieId: number): Observable<void> {
    return this.http.post<void>(`${this.base}/copies/${copieId}/remise`, {});
  }

  /** Code de depart et codes de prolongation, pour composer sans internet. */
  codesHorsLigne(examenId: number): Observable<CodesHorsLigne> {
    return this.http.get<CodesHorsLigne>(`${this.base}/examens/${examenId}/hors-ligne`);
  }

  /** Copies exportees en fichier par des appareils restes sans internet. */
  importerCopies(examenId: number, fichiers: File[]): Observable<ResultatImportCopie[]> {
    const donnees = new FormData();
    fichiers.forEach((f) => donnees.append('fichiers', f, f.name));
    return this.http.post<ResultatImportCopie[]>(`${this.base}/examens/${examenId}/copies-hors-ligne`, donnees);
  }

  // ------------------------------------------------------------ salle et camera

  entree(examenId: number): Observable<EntreeSalle> {
    return this.http.get<EntreeSalle>(`${this.base}/examens/${examenId}/entree`, { params: { origine: window.location.origin } });
  }

  photos(copieId: number): Observable<PhotoCopie[]> {
    return this.http.get<PhotoCopie[]>(`${this.base}/copies/${copieId}/photos`);
  }

  photo(photoId: number): Observable<Blob> {
    return this.http.get(`${this.base}/photos/${photoId}`, { responseType: 'blob' });
  }

  // ------------------------------------------------------------ correction et publication

  correction(examenId: number): Observable<ListeCorrection> {
    return this.http.get<ListeCorrection>(`${this.base}/examens/${examenId}/correction`);
  }

  ficheCorrection(copieId: number): Observable<FicheCorrection> {
    return this.http.get<FicheCorrection>(`${this.base}/correction/copies/${copieId}`);
  }

  enregistrerCorrection(copieId: number, saisie: SaisieCorrection): Observable<FicheCorrection> {
    return this.http.put<FicheCorrection>(`${this.base}/correction/copies/${copieId}`, saisie);
  }

  fichierCopie(copieId: number, questionId: number): Observable<Blob> {
    return this.http.get(`${this.base}/correction/copies/${copieId}/questions/${questionId}/fichier`, { responseType: 'blob' });
  }

  publierNotes(examenId: number, corrigeVisible: boolean, prevenir = false): Observable<ListeCorrection> {
    return this.http.post<ListeCorrection>(`${this.base}/examens/${examenId}/publication`, { corrigeVisible, prevenir });
  }

  retirerPublication(examenId: number): Observable<ListeCorrection> {
    return this.http.delete<ListeCorrection>(`${this.base}/examens/${examenId}/publication`);
  }

  // ------------------------------------------------------------ aide de l'IA

  iaActive(): Observable<{ active: boolean }> {
    return this.http.get<{ active: boolean }>(`${this.base}/correction/ia`);
  }

  suggestion(copieId: number, questionId: number): Observable<SuggestionIa> {
    return this.http.post<SuggestionIa>(`${this.base}/correction/copies/${copieId}/questions/${questionId}/suggestion`, {});
  }

  // ------------------------------------------------------------ statistiques et bulletins

  tableauDeBord(etablissementId: number): Observable<TableauProf> {
    return this.http.get<TableauProf>(`${this.base}/tableau-de-bord`, { params: { etablissementId } });
  }

  statistiques(examenId: number): Observable<StatistiquesExamen> {
    return this.http.get<StatistiquesExamen>(`${this.base}/examens/${examenId}/statistiques`);
  }

  bulletin(classeId: number, periodeId: number | null): Observable<BulletinClasse> {
    const params: Record<string, string> = { classeId: String(classeId) };
    if (periodeId) {
      params['periodeId'] = String(periodeId);
    }
    return this.http.get<BulletinClasse>(`${this.base}/bulletins`, { params });
  }

  bulletinPdf(classeId: number, periodeId: number | null, eleveId?: number): Observable<Blob> {
    const params: Record<string, string> = { classeId: String(classeId) };
    if (periodeId) {
      params['periodeId'] = String(periodeId);
    }
    if (eleveId) {
      params['eleveId'] = String(eleveId);
    }
    return this.http.get(`${this.base}/bulletins/pdf`, { params, responseType: 'blob' });
  }

  // ------------------------------------------------------------ certificats

  certificats(examenId: number): Observable<CertificatVue[]> {
    return this.http.get<CertificatVue[]>(`${this.base}/examens/${examenId}/certificats`);
  }

  certificatPdf(id: number): Observable<Blob> {
    return this.http.get(`${this.base}/certificats/${id}/pdf`, { responseType: 'blob' });
  }

  // ------------------------------------------------------------ import Excel

  importerEleves(etablissementId: number, classeId: number | null, envoyerIdentifiants: boolean, fichier: File): Observable<ResultatImportEleves> {
    const form = new FormData();
    form.append('fichier', fichier);
    const params: Record<string, string> = { etablissementId: String(etablissementId), envoyerIdentifiants: String(envoyerIdentifiants) };
    if (classeId) {
      params['classeId'] = String(classeId);
    }
    return this.http.post<ResultatImportEleves>(`${this.base}/eleves/import`, form, { params });
  }

  modeleEleves(): Observable<Blob> {
    return this.http.get(`${this.base}/eleves/import/modele`, { responseType: 'blob' });
  }

  importerQuestions(examenId: number, fichier: File): Observable<ResultatImportQuestions> {
    const form = new FormData();
    form.append('fichier', fichier);
    return this.http.post<ResultatImportQuestions>(`${this.base}/examens/${examenId}/questions/import`, form);
  }

  modeleQuestions(): Observable<Blob> {
    return this.http.get(`${this.base}/questions/import/modele`, { responseType: 'blob' });
  }

  // ------------------------------------------------------------ concours

  inscriptions(examenId: number): Observable<ListeInscriptions> {
    return this.http.get<ListeInscriptions>(`${this.base}/examens/${examenId}/inscriptions`);
  }

  // ------------------------------------------------------------ kit de salle

  /** Paquet a importer sur le kit (serveur en ligne). */
  paquetSalle(examenId: number): Observable<Blob> {
    return this.http.get(`${this.base}/examens/${examenId}/salle`, { params: { origine: window.location.origin }, responseType: 'blob' });
  }

  examensKit(): Observable<ExamenKit[]> {
    return this.http.get<ExamenKit[]>(`${this.base}/salle`);
  }

  importerPaquetSalle(fichier: File): Observable<ExamenKit> {
    const donnees = new FormData();
    donnees.append('fichier', fichier, fichier.name);
    return this.http.post<ExamenKit>(`${this.base}/salle/paquets`, donnees);
  }

  envoyerCopiesKit(examenId: number): Observable<ExamenKit> {
    return this.http.post<ExamenKit>(`${this.base}/salle/${examenId}/envoi`, {});
  }

  pinsKit(examenId: number): Observable<{ matricule: string; eleve: string; classe: string | null; pin: string }[]> {
    return this.http.get<{ matricule: string; eleve: string; classe: string | null; pin: string }[]>(`${this.base}/salle/${examenId}/pins`);
  }

  /** Annule les sujets telecharges (appareils et kit) : les questions redeviennent modifiables. */
  annulerTelechargements(examenId: number): Observable<void> {
    return this.http.delete<void>(`${this.base}/examens/${examenId}/hors-ligne/preparations`);
  }

  fichierCopiesKit(examenId: number): Observable<Blob> {
    return this.http.get(`${this.base}/salle/${examenId}/copies`, { responseType: 'blob' });
  }

  adresseKit(code: string): Observable<{ adresse: string; svg: string }> {
    return this.http.get<{ adresse: string; svg: string }>(`${this.base}/salle/adresse`,
      { params: { origine: window.location.origin, code } });
  }
}

/** Fait telecharger un fichier recu de l'API. */
export function telecharger(contenu: Blob, nom: string): void {
  const url = URL.createObjectURL(contenu);
  const a = document.createElement('a');
  a.href = url;
  a.download = nom;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 2000);
}
