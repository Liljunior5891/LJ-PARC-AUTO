import { BulletinEcole, Certificat, Inscription, MODES_ECOLE, PaiementScolarite, TYPES_CERTIFICAT, libelleDecision } from '../core/models/ecole';
import { imprimerDocument } from './ticket-pdv';

const nombre = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 });
const note = new Intl.NumberFormat('fr-FR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const f = (v: number | null | undefined) => (v == null ? '' : nombre.format(v));
const n = (v: number | null | undefined) => (v == null ? '—' : note.format(v));
const jour = (d: string | null | undefined) => (d ? new Date(d + (d.length === 10 ? 'T00:00:00' : '')).toLocaleDateString('fr-FR') : '');

function e(valeur: string | number | null | undefined): string {
  return String(valeur ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}

function entete(b: { etablissement: string | null; adresseEtablissement?: string | null; telephoneEtablissement?: string | null; logo?: string | null },
                titre: string, sousTitre: string): string {
  const coord = [b.adresseEtablissement, b.telephoneEtablissement].filter(Boolean).map(e).join(' · ');
  const logo = b.logo ? `<img class="logo" src="${b.logo.startsWith('data:') ? b.logo : 'data:image/png;base64,' + b.logo}" alt="">` : '';
  return `<header><div class="societe">${logo}<div><strong>${e(b.etablissement)}</strong><br><span class="petit">${coord}</span></div></div>
    <div class="titre"><h1>${e(titre)}</h1><div>${e(sousTitre)}</div></div></header>`;
}

/** Bulletin scolaire (A4) : matieres, moyennes, rangs, vie scolaire, appreciation et decision ; UE et credits a l'universite. */
export function htmlBulletinEcole(b: BulletinEcole): string {
  const lignes = b.lignes.map((l) => `<tr><td>${e(l.matiere)}</td><td class="c">${f(l.coefficient)}</td><td class="c">${n(l.noteClasse)}</td>
    <td class="c">${n(l.composition)}</td><td class="c fort">${n(l.moyenne)}</td><td class="c">${n(l.points)}</td>
    <td class="c">${l.rang ?? ''}</td><td class="c gris">${n(l.moyenneClasse)}</td><td>${e(l.appreciation)}</td></tr>`).join('');
  const ue = b.semestre ? `<table class="lignes"><thead><tr><th>UE</th><th>Intitulé</th><th class="c">Crédits</th><th class="c">Moyenne</th><th>Résultat</th></tr></thead><tbody>
    ${b.semestre.ues.map((u) => `<tr><td>${e(u.code)}</td><td>${e(u.nom)}</td><td class="c">${f(u.credits)}</td><td class="c">${n(u.moyenne)}</td>
      <td>${u.acquise ? (u.parCompensation ? 'Acquise par compensation' : 'Acquise') : 'Non acquise'}</td></tr>`).join('')}</tbody></table>
    <p><strong>Crédits acquis : ${f(b.semestre.creditsAcquis)} / ${f(b.semestre.creditsTotal)}</strong> — Semestre ${b.semestre.valide ? 'validé' : 'non validé'}</p>` : '';
  return `<section class="page">
  ${entete(b, 'Bulletin de notes', `${b.periode} — ${b.annee ?? ''}`)}
  <table class="identite">
    <tr><td>Élève</td><td><strong>${e(b.eleve)}</strong></td><td>Matricule</td><td>${e(b.matricule)}</td></tr>
    <tr><td>Classe</td><td>${e(b.classe)}${b.redoublant ? ' (redoublant)' : ''}</td><td>Effectif</td><td>${b.effectif}</td></tr>
    <tr><td>Né(e) le</td><td>${jour(b.dateNaissance)}</td><td>Sexe</td><td>${b.sexe === 'F' ? 'Féminin' : b.sexe === 'M' ? 'Masculin' : ''}</td></tr>
  </table>
  <table class="lignes">
    <thead><tr><th>Matière</th><th class="c">Coef.</th><th class="c">Note de classe</th><th class="c">Compo.</th><th class="c">Moyenne</th>
      <th class="c">Points</th><th class="c">Rang</th><th class="c">Moy. classe</th><th>Appréciation</th></tr></thead>
    <tbody>${lignes}</tbody>
    <tfoot><tr><td>Total</td><td class="c">${f(b.totalCoefficients)}</td><td></td><td></td><td></td><td class="c">${n(b.totalPoints)}</td><td colspan="3"></td></tr></tfoot>
  </table>
  ${ue}
  <div class="resultats">
    <div><span>Moyenne</span><strong>${n(b.moyenne)}/20</strong></div>
    <div><span>Rang</span><strong>${b.rang ? b.rang + ' / ' + b.effectif : '—'}</strong></div>
    <div><span>Mention</span><strong>${e(b.mention ?? '—')}</strong></div>
    ${b.moyenneAnnuelle != null ? `<div><span>Moyenne annuelle</span><strong>${n(b.moyenneAnnuelle)}${b.rangAnnuel ? ' — ' + b.rangAnnuel + 'e' : ''}</strong></div>` : ''}
  </div>
  <p class="petit">Moyenne de la classe : ${n(b.moyenneClasse)} · Plus forte : ${n(b.plusForte)} · Plus faible : ${n(b.plusFaible)}</p>
  <table class="identite">
    <tr><td>Absences</td><td>${b.heuresAbsence} h (dont ${b.heuresJustifiees} h justifiées)</td><td>Retards</td><td>${b.retards}</td></tr>
    <tr><td>Sanctions</td><td>${b.sanctions}</td><td>Décision</td><td>${e(libelleDecision(b.decision))}</td></tr>
  </table>
  <div class="appreciation"><span>Appréciation du conseil de classe</span><p>${e(b.appreciationConseil ?? '')}</p></div>
  <div class="signatures"><div>Le titulaire</div><div>Le chef d'établissement</div><div>Le parent</div></div>
</section>`;
}

/** Recu d'un encaissement de scolarite (A5). */
export function htmlRecu(p: PaiementScolarite, ins: Inscription | null, etablissement: string | null): string {
  const mode = MODES_ECOLE.find((m) => m.code === p.mode)?.libelle ?? p.mode;
  return `<section class="page recu">
  ${entete({ etablissement }, 'Reçu de scolarité', p.numero)}
  <table class="identite">
    <tr><td>Élève</td><td><strong>${e(p.eleve)}</strong></td><td>Matricule</td><td>${e(p.matricule)}</td></tr>
    <tr><td>Classe</td><td>${e(p.classe)}</td><td>Date</td><td>${jour(p.datePaiement)}</td></tr>
    <tr><td>Mode</td><td>${e(mode)}${p.reference ? ' · ' + e(p.reference) : ''}</td><td>Versé par</td><td>${e(p.payeur)}</td></tr>
  </table>
  <div class="net"><span>Montant reçu</span><strong>${f(p.montant)} F</strong></div>
  ${ins ? `<p>Total dû sur l'année : ${f(ins.situation.du)} F · Déjà payé : ${f(ins.situation.paye)} F · <strong>Reste à payer : ${f(ins.situation.reste)} F</strong></p>` : ''}
  ${p.statut === 'ANNULE' ? `<p class="annule">REÇU ANNULÉ — ${e(p.motifAnnulation)}</p>` : ''}
  <div class="signatures"><div>Le caissier : ${e(p.auteur)}</div><div>Le payeur</div></div>
</section>`;
}

const STYLE = `<style>
  @page { size: A4; margin: 12mm; }
  body { font: 10pt Arial, sans-serif; color: #111; margin: 0; }
  .page { page-break-after: always; } .page:last-child { page-break-after: auto; }
  header { display: flex; justify-content: space-between; align-items: flex-start; border-bottom: 2px solid #111; padding-bottom: 3mm; margin-bottom: 4mm; }
  .societe { display: flex; gap: 3mm; align-items: center; } .logo { max-width: 30mm; max-height: 18mm; }
  .titre { text-align: right; } h1 { margin: 0; font-size: 15pt; text-transform: uppercase; }
  table { width: 100%; border-collapse: collapse; margin-bottom: 3mm; }
  .identite td { padding: 1.2mm 2mm; border: 1px solid #bbb; } .identite td:nth-child(odd) { background: #f2f2f2; width: 16%; }
  .lignes th { background: #222; color: #fff; padding: 1.4mm 1.5mm; text-align: left; font-size: 8.5pt; }
  .lignes td { padding: 1.2mm 1.5mm; border-bottom: 1px solid #ddd; font-size: 9.5pt; }
  .lignes tfoot td { border-top: 2px solid #111; font-weight: 700; }
  .c { text-align: center; } .fort { font-weight: 700; } .gris { color: #666; }
  .resultats { display: flex; gap: 3mm; margin: 2mm 0; } .resultats div { flex: 1; border: 2px solid #111; padding: 2mm 3mm; }
  .resultats span { display: block; font-size: 8pt; text-transform: uppercase; color: #444; } .resultats strong { font-size: 13pt; }
  .appreciation { border: 1px solid #bbb; padding: 2mm 3mm; min-height: 16mm; } .appreciation span { font-size: 8pt; text-transform: uppercase; color: #444; }
  .appreciation p { margin: 1mm 0 0; }
  .net { display: flex; justify-content: space-between; align-items: center; border: 2px solid #111; padding: 3mm 4mm; font-size: 12pt; margin: 3mm 0; }
  .net strong { font-size: 16pt; } .annule { color: #b00; font-weight: 700; }
  .petit { font-size: 8.5pt; color: #444; }
  .signatures { display: flex; justify-content: space-between; margin: 8mm 6mm 12mm; }
  .recu { max-height: 140mm; }
  .attestation { font-size: 12pt; line-height: 1.9; margin: 14mm 6mm; } .attestation p { margin: 0 0 6mm; }
  .fait { text-align: right; margin: 0 6mm; line-height: 1.8; } .fait .signe { margin-top: 24mm; font-weight: 700; }
</style>`;

export function imprimerBulletinsEcole(bulletins: BulletinEcole[]): void {
  imprimerDocument(`<!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><title>Bulletins</title>${STYLE}</head>
<body>${bulletins.map(htmlBulletinEcole).join('')}</body></html>`);
}

const dateLongue = (d: string) => new Date(d + 'T00:00:00').toLocaleDateString('fr-FR', { day: 'numeric', month: 'long', year: 'numeric' });

/** Certificat de scolarite, attestation d'inscription ou releve de notes (A4), avec son numero au registre. */
export function htmlCertificat(c: Certificat): string {
  const titre = TYPES_CERTIFICAT.find((t) => t.code === c.type)?.libelle ?? c.type;
  const accord = c.sexe === 'F' ? 'e' : c.sexe === 'M' ? '' : '(e)';
  const eleve = `<strong>${e(c.eleve)}</strong>${c.dateNaissance ? `, né${accord} le ${dateLongue(c.dateNaissance)},` : ','} matricule <strong>${e(c.matricule)}</strong>,`;
  const annee = `l'année scolaire <strong>${e(c.annee)}</strong>`;
  const texte = c.type === 'RELEVE_NOTES' ? releve(c)
    : `<div class="attestation"><p>Je soussigné(e), ${c.signataire ? `<strong>${e(c.signataire)}</strong>, ` : ''}responsable de l'établissement <strong>${e(c.etablissement)}</strong>,
      ${c.type === 'ATTESTATION_INSCRIPTION' ? 'atteste' : 'certifie'} que ${eleve}
      ${c.type === 'ATTESTATION_INSCRIPTION'
        ? `est inscrit${accord} en classe de <strong>${e(c.classe)}</strong> pour ${annee}, sous le numéro ${e(c.numeroInscription)}, depuis le ${dateLongue(c.dateInscription)}.`
        : c.statut === 'ACTIVE' ? `suit régulièrement les cours en classe de <strong>${e(c.classe)}</strong> au titre de ${annee}.`
          : `a été inscrit${accord} en classe de <strong>${e(c.classe)}</strong> au titre de ${annee} et a quitté l'établissement en cours d'année.`}</p>
      <p>En foi de quoi ${c.type === 'ATTESTATION_INSCRIPTION' ? 'la présente attestation est délivrée' : 'le présent certificat est délivré'} pour servir et valoir ce que de droit.</p></div>`;
  return `<section class="page">${entete(c, titre, `N° ${c.numero}`)}${texte}
    <div class="fait">Fait ${c.ville ? 'à ' + e(c.ville) + ', ' : ''}le ${dateLongue(c.delivreLe)}<br>Le chef d'établissement<div class="signe">${e(c.signataire)}</div></div></section>`;
}

/** Une colonne par periode publiee, et la moyenne generale en pied. */
function releve(c: Certificat): string {
  const matieres = new Map<number, string>();
  c.bulletins.forEach((b) => b.lignes.forEach((l) => matieres.set(l.matiereId, l.matiere)));
  const pied = (libelle: string, valeur: (b: BulletinEcole) => string) =>
    `<tr><td>${libelle}</td>${c.bulletins.map((b) => `<td class="c">${valeur(b)}</td>`).join('')}</tr>`;
  return `<table class="identite">
    <tr><td>Élève</td><td><strong>${e(c.eleve)}</strong></td><td>Matricule</td><td>${e(c.matricule)}</td></tr>
    <tr><td>Classe</td><td>${e(c.classe)}</td><td>Année</td><td>${e(c.annee)}</td></tr>
    <tr><td>Né(e) le</td><td>${jour(c.dateNaissance)}</td><td>Sexe</td><td>${c.sexe === 'F' ? 'Féminin' : c.sexe === 'M' ? 'Masculin' : ''}</td></tr></table>
    <table class="lignes"><thead><tr><th>Matière</th>${c.bulletins.map((b) => `<th class="c">${e(b.periode)}</th>`).join('')}</tr></thead>
    <tbody>${[...matieres].map(([id, nom]) => `<tr><td>${e(nom)}</td>${c.bulletins.map((b) =>
      `<td class="c">${n(b.lignes.find((l) => l.matiereId === id)?.moyenne)}</td>`).join('')}</tr>`).join('')}</tbody>
    <tfoot>${pied('Moyenne générale', (b) => n(b.moyenne) + '/20')}${pied('Rang', (b) => (b.rang ? `${b.rang} / ${b.effectif}` : '—'))}
    ${c.bulletins.some((b) => b.semestre) ? pied('Crédits acquis', (b) => (b.semestre ? `${f(b.semestre.creditsAcquis)} / ${f(b.semestre.creditsTotal)}` : '—')) : ''}</tfoot></table>`;
}

export function imprimerCertificat(c: Certificat): void {
  imprimerDocument(`<!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><title>${e(c.numero)}</title>${STYLE}</head>
<body>${htmlCertificat(c)}</body></html>`);
}

export function imprimerRecu(p: PaiementScolarite, ins: Inscription | null, etablissement: string | null): void {
  imprimerDocument(`<!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><title>Reçu ${e(p.numero)}</title>${STYLE}</head>
<body>${htmlRecu(p, ins, etablissement)}</body></html>`);
}
