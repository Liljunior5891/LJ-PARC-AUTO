import { FicheReservation, PaiementHotel, libelleModeHotel } from '../core/models/hotel';
import { Societe } from '../core/models/parametrage';
import { RECU, imprimerDocument } from './ticket-pdv';

const nombre = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 0 });
const f = (v: number | null | undefined) => (v == null ? '' : nombre.format(v));
const jour = (d: string | null | undefined) => (d ? new Date(d + (d.length === 10 ? 'T00:00:00' : '')).toLocaleDateString('fr-FR') : '');

function e(valeur: string | number | null | undefined): string {
  return String(valeur ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}

function entete(s: Partial<Societe> | null, titre: string, sousTitre: string): string {
  const coord = [s?.adresse, s?.ville, s?.telephone].filter(Boolean).map(e).join(' · ');
  const legal = [s?.nif ? 'NIF ' + s.nif : '', s?.rccm ? 'RCCM ' + s.rccm : ''].filter(Boolean).map(e).join(' · ');
  const logo = s?.logo ? `<img class="logo" src="${s.logo}" alt="">` : '';
  return `<header><div class="societe">${logo}<div><strong>${e(s?.nom)}</strong><br><span class="petit">${coord}</span>
    ${legal ? `<br><span class="petit">${legal}</span>` : ''}</div></div>
    <div class="titre"><h1>${e(titre)}</h1><div>${e(sousTitre)}</div></div></header>`;
}

const STYLE = `<style>
  @page { size: A4; margin: 12mm; }
  body { font: 10pt Arial, sans-serif; color: #111; margin: 0; }
  header { display: flex; justify-content: space-between; align-items: flex-start; border-bottom: 2px solid #111; padding-bottom: 3mm; margin-bottom: 4mm; }
  .societe { display: flex; gap: 3mm; align-items: center; } .logo { max-width: 30mm; max-height: 18mm; }
  .titre { text-align: right; } h1 { margin: 0; font-size: 15pt; text-transform: uppercase; }
  table { width: 100%; border-collapse: collapse; margin-bottom: 3mm; }
  .identite td { padding: 1.2mm 2mm; border: 1px solid #bbb; } .identite td:nth-child(odd) { background: #f2f2f2; width: 16%; }
  .lignes th { background: #222; color: #fff; padding: 1.4mm 1.5mm; text-align: left; font-size: 8.5pt; }
  .lignes td { padding: 1.2mm 1.5mm; border-bottom: 1px solid #ddd; font-size: 9.5pt; }
  .n { text-align: right; white-space: nowrap; }
  .totaux { width: 45%; margin-left: auto; } .totaux td { padding: 1.2mm 2mm; } .totaux tr.fort td { border-top: 2px solid #111; font-weight: 700; font-size: 11pt; }
  .net { display: flex; justify-content: space-between; align-items: center; border: 2px solid #111; padding: 3mm 4mm; font-size: 12pt; margin: 3mm 0; }
  .net strong { font-size: 16pt; } .annule { color: #b00; font-weight: 700; }
  .petit { font-size: 8.5pt; color: #444; }
  .signatures { display: flex; justify-content: space-between; margin: 10mm 6mm; }
  .recu { max-height: 140mm; }
</style>`;

/** Facture du sejour (A4) : nuits, taxe, extras, restaurant, remise, paiements et solde. */
export function imprimerFactureSejour(fiche: FicheReservation, societe: Partial<Societe> | null): void {
  const r = fiche.reservation;
  const o = fiche.folio;
  const lignes = o.lignes.map((l) => `<tr><td>${jour(l.date)}</td><td>${e(l.libelle)}</td><td class="n">${f(l.quantite)}</td>
    <td class="n">${f(l.prixUnitaire)}</td><td class="n">${f(l.montant)}</td></tr>`).join('');
  const paiements = fiche.paiements.filter((p) => p.statut === 'VALIDE').map((p) => `<tr><td>${jour(p.datePaiement)}</td>
    <td>${e(p.numero)} — ${e(libelleModeHotel(p.mode))}${p.reference ? ' · ' + e(p.reference) : ''}</td><td class="n">${f(p.montant)}</td></tr>`).join('');
  const titre = r.factureNumero ? 'Facture' : 'Note du séjour';
  imprimerDocument(`<!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><title>${titre} ${e(r.factureNumero ?? r.numero)}</title>${STYLE}</head><body>
  ${entete(societe, titre, r.factureNumero ? `${r.factureNumero} — ${jour(r.depart)}` : r.numero)}
  <table class="identite">
    <tr><td>Client</td><td><strong>${e(r.clientNom)}</strong></td><td>Réservation</td><td>${e(r.numero)}</td></tr>
    <tr><td>Chambre</td><td>${e(r.chambre)} — ${e(r.typeNom)}</td><td>Personnes</td><td>${r.adultes} adulte(s)${r.enfants ? ', ' + r.enfants + ' enfant(s)' : ''}</td></tr>
    <tr><td>Arrivée</td><td>${jour(r.arrivee)}</td><td>Départ</td><td>${jour(r.depart)} (${r.nuits} nuit(s))</td></tr>
    ${r.pieceNumero ? `<tr><td>Pièce</td><td>${e(r.pieceType)} ${e(r.pieceNumero)}</td><td>Téléphone</td><td>${e(r.telephone)}</td></tr>` : ''}
  </table>
  <table class="lignes"><thead><tr><th>Date</th><th>Désignation</th><th class="n">Qté</th><th class="n">Prix</th><th class="n">Montant</th></tr></thead>
    <tbody>${lignes}</tbody></table>
  <table class="totaux">
    <tr class="fort"><td>Total</td><td class="n">${f(o.total)} F</td></tr>
    <tr><td>Déjà payé</td><td class="n">${f(o.paye)} F</td></tr>
    <tr class="fort"><td>Reste à payer</td><td class="n">${f(o.solde)} F</td></tr>
  </table>
  ${paiements ? `<table class="lignes"><thead><tr><th>Date</th><th>Paiement</th><th class="n">Montant</th></tr></thead><tbody>${paiements}</tbody></table>` : ''}
  ${societe?.mentionsFacture ? `<p class="petit">${e(societe.mentionsFacture)}</p>` : ''}
  <div class="signatures"><div>La réception</div><div>Le client</div></div>
</body></html>`);
}

/** Recu d'un encaissement au format ticket de caisse (80 mm) : remis au client a chaque paiement. */
export function imprimerTicketHotel(p: PaiementHotel, fiche: FicheReservation, societe: Partial<Societe> | null): void {
  imprimerDocument(ticketHotel(p, fiche, societe));
}

export function ticketHotel(p: PaiementHotel, fiche: FicheReservation, societe: Partial<Societe> | null): string {
  const r = fiche.reservation;
  const o = fiche.folio;
  const coord = [societe?.adresse, societe?.ville, societe?.telephone].filter(Boolean).map(e).join(' · ');
  const ligne = (libelle: string, montant: number) => `<tr><td>${libelle}</td><td class="n">${f(montant)} F</td></tr>`;
  return `<!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><title>Reçu ${e(p.numero)}</title><style>
  @page { size: 80mm auto; margin: 0; }
  * { box-sizing: border-box; }
  body { width: 80mm; margin: 0; padding: 4mm 4mm 8mm; font: ${RECU.corps} 'Courier New', monospace; color: #000; }
  .centre { text-align: center; } .petit { font-size: ${RECU.petit}; }
  .logo { max-width: 40mm; max-height: 18mm; display: block; margin: 0 auto 2mm; }
  h1 { margin: 0; font-size: ${RECU.titre}; } h2 { margin: 1mm 0; font-size: ${RECU.sousTitre}; }
  hr { border: none; border-top: 1px dashed #000; margin: 2mm 0; }
  table { width: 100%; border-collapse: collapse; } td { padding: 0; vertical-align: top; }
  .n { text-align: right; white-space: nowrap; }
  .total td { padding: 1mm 0; font-size: ${RECU.total}; font-weight: bold; }
  .annule { margin: 2mm 0; padding: 1mm; border: 2px solid #000; text-align: center; font-weight: bold; }
</style></head><body>
  <div class="centre">
    ${societe?.logo ? `<img class="logo" src="${societe.logo}" alt="">` : ''}
    <h1>${e(societe?.nom)}</h1>
    ${coord ? `<div class="petit">${coord}</div>` : ''}
    ${societe?.nif ? `<div class="petit">NIF : ${e(societe.nif)}</div>` : ''}
    <h2>REÇU DE PAIEMENT</h2>
  </div>
  <hr>
  <div>Reçu : <b>${e(p.numero)}</b></div>
  <div>Date : ${jour(p.datePaiement)}</div>
  ${p.auteur ? `<div>Reçu par : ${e(p.auteur)}</div>` : ''}
  <div>Client : <b>${e(r.clientNom)}</b></div>
  ${p.statut === 'ANNULE' ? '<div class="annule">REÇU ANNULÉ</div>' : ''}
  <hr>
  <div><b>Chambre ${e(r.chambre)}</b> - ${e(r.typeNom)}</div>
  <div>Du ${jour(r.arrivee)} au ${jour(r.depart)} (${r.nuits} nuit${r.nuits > 1 ? 's' : ''})</div>
  <div class="petit">Réservation ${e(r.numero)}</div>
  <hr>
  <table>
    <tr class="total"><td>PAYÉ</td><td class="n">${f(p.montant)} F</td></tr>
    <tr><td colspan="2">${e(libelleModeHotel(p.mode))}${p.reference ? ' - Réf. ' + e(p.reference) : ''}</td></tr>
  </table>
  <hr>
  <table>
    ${ligne('Total du séjour', o.total)}
    ${ligne('Déjà payé', o.paye)}
    ${ligne('<b>Reste à payer</b>', o.solde)}
  </table>
  <hr>
  <div class="centre">Merci et bon séjour !</div>
  <div class="centre petit">La facture complète est remise au départ.</div>
</body></html>`;
}

/** Recu d'un encaissement en A4 (acompte ou reglement). */
export function imprimerRecuHotel(p: PaiementHotel, fiche: FicheReservation, societe: Partial<Societe> | null): void {
  const r = fiche.reservation;
  imprimerDocument(`<!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><title>Reçu ${e(p.numero)}</title>${STYLE}</head><body>
  <section class="recu">
  ${entete(societe, 'Reçu', p.numero)}
  <table class="identite">
    <tr><td>Client</td><td><strong>${e(r.clientNom)}</strong></td><td>Réservation</td><td>${e(r.numero)}</td></tr>
    <tr><td>Chambre</td><td>${e(r.chambre)}</td><td>Date</td><td>${jour(p.datePaiement)}</td></tr>
    <tr><td>Mode</td><td>${e(libelleModeHotel(p.mode))}${p.reference ? ' · ' + e(p.reference) : ''}</td><td>Reçu par</td><td>${e(p.auteur)}</td></tr>
  </table>
  <div class="net"><span>Montant reçu</span><strong>${f(p.montant)} F</strong></div>
  <p>Total du séjour : ${f(fiche.folio.total)} F · Payé : ${f(fiche.folio.paye)} F · <strong>Reste : ${f(fiche.folio.solde)} F</strong></p>
  ${p.statut === 'ANNULE' ? `<p class="annule">REÇU ANNULÉ — ${e(p.motifAnnulation)}</p>` : ''}
  </section></body></html>`);
}
