import { PlancheBadges, TypeBadge } from '../core/models/ecole';
import { imprimerDocument } from './ticket-pdv';

function e(valeur: string | null | undefined): string {
  return String(valeur ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}

const MODELES: Record<TypeBadge, { titre: string; couleur: string }> = {
  ELEVE: { titre: 'Carte d\'élève', couleur: '#14508c' },
  PROF: { titre: 'Professeur', couleur: '#1b6b45' },
  PERSONNEL: { titre: 'Personnel', couleur: '#8a4b08' }
};

/** Badges au format carte bancaire (85,6 x 54 mm), dix par A4, avec un trait de coupe. */
export function htmlBadges(p: PlancheBadges, type: TypeBadge, annee: string): string {
  const m = MODELES[type];
  const logo = p.logo ? `<img class="logo" src="data:image/png;base64,${p.logo}" alt="">` : '';
  const cartes = p.badges.map((b) => {
    const initiales = b.nom.split(/\s+/).map((x) => x[0]).slice(0, 2).join('').toUpperCase();
    const naissance = b.dateNaissance ? `<div>Né(e) le ${b.dateNaissance.split('-').reverse().join('/')}</div>` : '';
    return `<article>
  <header>${logo}<strong>${e(p.etablissement)}</strong><span>${e(m.titre)}</span></header>
  <div class="corps">
    ${b.photo ? `<img class="photo" src="${e(b.photo)}" alt="">` : `<div class="photo vide">${e(initiales)}</div>`}
    <div class="textes"><div class="nom${b.nom.length > 24 ? ' long' : ''}">${e(b.nom)}</div><div class="fonction">${e(b.fonction)}</div>${naissance}<div>N° <b>${e(b.numero)}</b></div></div>
    <div class="qr">${b.qr}</div>
  </div>
  <footer><span>${e(annee)}</span><span>${p.telephone ? 'Si trouvé, appelez le ' + e(p.telephone) : ''}</span></footer>
</article>`;
  }).join('');
  return `<!DOCTYPE html><html lang="fr"><head><meta charset="utf-8"><title>Badges</title><style>
  @page { size: A4; margin: 12mm 17mm; }
  * { box-sizing: border-box; -webkit-print-color-adjust: exact; print-color-adjust: exact; }
  body { margin: 0; font: 7.5pt Arial, sans-serif; color: #111; }
  main { display: flex; flex-wrap: wrap; }
  article { display: flex; flex-direction: column; width: 85.6mm; height: 54mm; border: 0.2mm dashed #999; break-inside: avoid; overflow: hidden; }
  header { display: flex; align-items: center; gap: 2mm; height: 12mm; padding: 0 3mm; background: ${m.couleur}; color: #fff; }
  header strong { flex: 1; font-size: 9pt; line-height: 1.1; max-height: 9mm; overflow: hidden; } header span { font-size: 7.5pt; white-space: nowrap; }
  .logo { width: 9mm; height: 9mm; object-fit: contain; background: #fff; border-radius: 1mm; padding: 0.5mm; }
  .corps { flex: 1; display: flex; align-items: center; gap: 2.5mm; padding: 0 3mm; min-height: 0; }
  .photo { flex: none; width: 24mm; height: 28mm; object-fit: cover; border-radius: 1mm; }
  .photo.vide { display: grid; place-items: center; background: #e8ebef; color: #555; font-size: 16pt; font-weight: bold; }
  .textes { flex: 1; min-width: 0; line-height: 1.45; } .nom { font-size: 10pt; font-weight: bold; line-height: 1.15; max-height: 12mm; overflow: hidden; overflow-wrap: anywhere; }
  .nom.long { font-size: 8pt; }
  .fonction { color: ${m.couleur}; font-weight: bold; font-size: 8.5pt; line-height: 1.2; max-height: 7mm; overflow: hidden; }
  .qr { flex: none; width: 19mm; } .qr svg { display: block; width: 19mm; height: 19mm; }
  footer { display: flex; justify-content: space-between; height: 6mm; align-items: center; padding: 0 3mm; border-top: 0.2mm solid #ddd; color: #444; font-size: 6.5pt; }
</style></head><body><main>${cartes}</main></body></html>`;
}

export function imprimerBadges(p: PlancheBadges, type: TypeBadge, annee: string): void {
  imprimerDocument(htmlBadges(p, type, annee));
}
