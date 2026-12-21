import { Bulletin, LigneBulletin, MODES_SALAIRE, libelleMois } from '../core/models/paie';
import { Societe } from '../core/models/parametrage';
import { imprimerDocument } from './ticket-pdv';

const nombre = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 });
const f = (v: number | null | undefined) => (v == null ? '' : nombre.format(v));

function echapper(valeur: string | number | null | undefined): string {
  return String(valeur ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}

function ligne(l: LigneBulletin): string {
  const gain = l.nature === 'GAIN';
  const taux = l.taux != null ? `${String(l.taux).replace('.', ',')} %` : '';
  return `<tr><td>${echapper(l.libelle)}</td><td class="n">${f(l.base)}</td><td class="n">${taux}</td>
    <td class="n">${gain ? f(l.montant) : ''}</td><td class="n">${gain ? '' : f(l.montant)}</td>
    <td class="n gris">${f(l.montantEmployeur)}</td></tr>`;
}

/** Bulletin de paie en A4 : entete de l'entreprise, employe, lignes, totaux et net a payer. */
export function htmlBulletin(b: Bulletin, societe: Societe | null): string {
  const mode = MODES_SALAIRE.find((m) => m.code === (b.modePaiement ?? b.modePrevu))?.libelle ?? '';
  const coordonnees = [societe?.adresse, societe?.ville, societe?.telephone].filter(Boolean).map(echapper).join(' · ');
  return `<section class="page">
  <header>
    <div class="societe">
      ${societe?.logo ? `<img class="logo" src="${societe.logo}" alt="">` : ''}
      <div><strong>${echapper(societe?.nom)}</strong><br><span class="petit">${coordonnees}</span>
      ${societe?.nif ? `<br><span class="petit">NIF : ${echapper(societe.nif)}</span>` : ''}</div>
    </div>
    <div class="titre"><h1>Bulletin de paie</h1><div>${echapper(libelleMois(b.mois))}</div></div>
  </header>
  <table class="identite">
    <tr><td>Employe</td><td><strong>${echapper(b.nom)}</strong></td><td>Matricule</td><td>${echapper(b.matricule)}</td></tr>
    <tr><td>Fonction</td><td>${echapper(b.fonction)}</td><td>N° CNSS</td><td>${echapper(b.numeroCnss)}</td></tr>
    <tr><td>Salaire de base</td><td>${f(b.salaireBase)} F</td><td>Personnes a charge</td><td>${b.personnesACharge}</td></tr>
  </table>
  <table class="lignes">
    <thead><tr><th>Rubrique</th><th class="n">Base</th><th class="n">Taux</th><th class="n">Gains</th><th class="n">Retenues</th><th class="n">Part employeur</th></tr></thead>
    <tbody>${b.lignes.map(ligne).join('')}</tbody>
  </table>
  <table class="totaux">
    <tr><td>Salaire brut</td><td class="n">${f(b.brut)} F</td><td>Cotisations salariales</td><td class="n">${f(b.cotisationsSalariales)} F</td></tr>
    <tr><td>Base imposable</td><td class="n">${f(b.baseImposable)} F</td><td>IRPP</td><td class="n">${f(b.irpp)} F</td></tr>
    <tr><td>Charges patronales</td><td class="n">${f(b.cotisationsPatronales)} F</td><td>Autres retenues</td><td class="n">${f(b.retenues)} F</td></tr>
  </table>
  <div class="net"><span>Net a payer</span><strong>${f(b.netAPayer)} F</strong></div>
  <p class="petit">Paiement : ${echapper(mode)}${b.payeLe ? ` le ${new Date(b.payeLe).toLocaleDateString('fr-FR')}` : ''}${b.referencePaiement ? ` · Ref. ${echapper(b.referencePaiement)}` : ''}
  ${b.joursAbsence || b.minutesRetard ? ` · Absences : ${b.joursAbsence} j · Retards : ${b.minutesRetard} min` : ''}</p>
  <div class="signatures"><div>L'employeur</div><div>L'employe</div></div>
  <p class="petit centre">Conservez ce bulletin sans limite de duree.</p>
</section>`;
}

const STYLE = `<style>
  @page { size: A4; margin: 14mm; }
  body { font: 10.5pt Arial, sans-serif; color: #111; margin: 0; }
  .page { page-break-after: always; }
  .page:last-child { page-break-after: auto; }
  header { display: flex; justify-content: space-between; align-items: flex-start; border-bottom: 2px solid #111; padding-bottom: 3mm; margin-bottom: 4mm; }
  .societe { display: flex; gap: 3mm; align-items: center; }
  .logo { max-width: 32mm; max-height: 18mm; }
  .titre { text-align: right; } h1 { margin: 0; font-size: 16pt; text-transform: uppercase; }
  table { width: 100%; border-collapse: collapse; margin-bottom: 4mm; }
  .identite td { padding: 1.2mm 2mm; border: 1px solid #bbb; } .identite td:nth-child(odd) { background: #f2f2f2; width: 18%; }
  .lignes th { background: #222; color: #fff; padding: 1.5mm 2mm; text-align: left; font-size: 9pt; }
  .lignes td { padding: 1.2mm 2mm; border-bottom: 1px solid #ddd; }
  .totaux td { padding: 1.2mm 2mm; border: 1px solid #bbb; } .totaux td:nth-child(odd) { background: #f2f2f2; }
  .n { text-align: right; white-space: nowrap; } .gris { color: #666; }
  .net { display: flex; justify-content: space-between; align-items: center; border: 2px solid #111; padding: 3mm 4mm; font-size: 13pt; margin-bottom: 3mm; }
  .net strong { font-size: 16pt; }
  .petit { font-size: 8.5pt; color: #444; } .centre { text-align: center; }
  .signatures { display: flex; justify-content: space-between; margin: 8mm 10mm 14mm; }
</style>`;

/** Imprime un ou plusieurs bulletins, un par page. */
export function imprimerBulletins(bulletins: Bulletin[], societe: Societe | null): void {
  imprimerDocument(`<!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><title>Bulletins de paie</title>${STYLE}</head>
<body>${bulletins.map((b) => htmlBulletin(b, societe)).join('')}</body></html>`);
}
