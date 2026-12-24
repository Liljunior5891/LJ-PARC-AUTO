import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { forkJoin } from 'rxjs';
import { ReglagesRestauration } from '../../../core/models/restauration';
import { RestaurationService } from '../../../core/services/restauration.service';
import { SocieteService } from '../../../core/services/societe.service';
import { imprimerDocument } from '../../../shared/ticket-pdv';

/** Code QR d'une table ou d'une chambre : le dessin SVG et son adresse d'affichage dans la page. */
interface CodeLieu {
  id: number;
  lieu: 'tables' | 'chambres-qr';
  /** « Table T1 », « Chambre 12 ». */
  nom: string;
  jeton: string;
  /** Salle, ou etage de l'hotel. */
  groupe: string;
  svg: string;
  image: string;
}

/**
 * Commande par code QR : reglages de l'etablissement et codes a imprimer pour
 * chaque table et chaque chambre de l'hotel. Le client qui scanne le code ouvre
 * la carte en ligne, commande, suit sa commande et appelle un serveur.
 */
@Component({
  selector: 'app-codes-qr-pdv',
  imports: [FormsModule],
  templateUrl: './codes-qr.html',
  styleUrl: './codes-qr.scss'
})
export class CodesQrPdv implements OnInit {
  private readonly service = inject(RestaurationService);
  private readonly societeService = inject(SocieteService);

  readonly reglages = signal<ReglagesRestauration | null>(null);
  readonly codes = signal<CodeLieu[]>([]);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly chargement = signal(true);

  formulaire: ReglagesRestauration = { qrActif: true, qrValidation: true, messageAccueil: '' };

  readonly origine = window.location.origin;
  readonly parGroupe = computed(() => {
    const groupes = new Map<string, CodeLieu[]>();
    for (const c of this.codes()) {
      groupes.set(c.groupe, [...(groupes.get(c.groupe) ?? []), c]);
    }
    return [...groupes.entries()].map(([nom, codes]) => ({ nom, codes }));
  });

  constructor() {
    inject(DestroyRef).onDestroy(() => this.codes().forEach((c) => URL.revokeObjectURL(c.image)));
  }

  ngOnInit(): void {
    this.service.reglages().subscribe({
      next: (r) => {
        this.reglages.set(r);
        this.formulaire = { ...r, messageAccueil: r.messageAccueil ?? '' };
      },
      error: (e) => this.erreur.set(this.message(e, 'Chargement des reglages impossible.'))
    });
    this.chargerCodes();
  }

  lien(code: CodeLieu): string {
    return `${this.origine}/t/${code.jeton}`;
  }

  enregistrer(): void {
    this.succes.set(null);
    this.service.modifierReglages({ ...this.formulaire, messageAccueil: this.formulaire.messageAccueil?.trim() || null })
      .subscribe({
        next: (r) => {
          this.reglages.set(r);
          this.succes.set('Reglages enregistres.');
        },
        error: (e) => this.erreur.set(this.message(e, 'Enregistrement impossible.'))
      });
  }

  renouveler(code: CodeLieu): void {
    this.service.renouvelerJeton(code.id, code.lieu).subscribe({
      next: () => {
        this.succes.set(`Nouveau code pour « ${code.nom} » : imprimez-le pour remplacer l'ancien.`);
        this.chargerCodes();
      },
      error: (e) => this.erreur.set(this.message(e, 'Renouvellement impossible.'))
    });
  }

  imprimer(codes: CodeLieu[] = this.codes()): void {
    this.societeService.lire().subscribe({
      next: (societe) => imprimerDocument(this.feuille(codes, societe?.nom ?? '')),
      error: () => imprimerDocument(this.feuille(codes, ''))
    });
  }

  private chargerCodes(): void {
    this.chargement.set(true);
    forkJoin({ salles: this.service.salles(), tables: this.service.tables(), chambres: this.service.chambresQr() }).subscribe({
      next: ({ salles, tables, chambres }) => {
        const numerique = new Intl.Collator('fr', { numeric: true });
        const lieux: Omit<CodeLieu, 'svg' | 'image'>[] = [
          ...tables.filter((t) => t.actif).map((t) => ({
            id: t.id, lieu: 'tables' as const, nom: `Table ${t.nom}`, jeton: t.jetonQr,
            groupe: salles.find((s) => s.id === t.salleId)?.nom ?? ''
          })),
          ...chambres.sort((a, b) => numerique.compare(a.etage ?? '', b.etage ?? '') || numerique.compare(a.numero, b.numero)).map((c) => ({
            id: c.id, lieu: 'chambres-qr' as const, nom: `Chambre ${c.numero}`, jeton: c.jetonQr,
            groupe: c.etage?.trim() ? `Chambres, étage ${c.etage.trim()}` : 'Chambres'
          }))
        ];
        if (lieux.length === 0) {
          this.codes.set([]);
          this.chargement.set(false);
          return;
        }
        forkJoin(lieux.map((l) => this.service.codeQr(l.id, l.lieu))).subscribe({
          next: (svgs) => {
            this.codes().forEach((c) => URL.revokeObjectURL(c.image));
            this.codes.set(lieux.map((l, i) => ({
              ...l,
              svg: svgs[i],
              image: URL.createObjectURL(new Blob([svgs[i]], { type: 'image/svg+xml' }))
            })));
            this.chargement.set(false);
          },
          error: (e) => {
            this.chargement.set(false);
            this.erreur.set(this.message(e, 'Generation des codes impossible.'));
          }
        });
      },
      error: (e) => {
        this.chargement.set(false);
        this.erreur.set(this.message(e, 'Chargement des tables et des chambres impossible.'));
      }
    });
  }

  /** Chevalets a poser sur les tables et dans les chambres : deux par ligne, a decouper. */
  private feuille(codes: CodeLieu[], etablissement: string): string {
    const echapper = (v: string) => v.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
    const cartes = codes.map((c) => `
      <div class="chevalet">
        <div class="etab">${echapper(etablissement)}</div>
        <div class="qr">${c.svg}</div>
        <div class="table">${echapper(c.nom)}</div>
        <div class="appel">${c.lieu === 'chambres-qr' ? 'Scannez pour commander depuis votre chambre' : 'Scannez pour voir la carte et commander'}</div>
      </div>`).join('');
    return `<!doctype html><html lang="fr"><head><meta charset="utf-8"><title>Codes QR</title>
<style>
  @page { size: A4; margin: 12mm; }
  body { margin: 0; font-family: Arial, sans-serif; color: #111; }
  .grille { display: grid; grid-template-columns: 1fr 1fr; gap: 8mm; }
  .chevalet { break-inside: avoid; padding: 8mm; border: 1px dashed #999; border-radius: 4mm; text-align: center; }
  .etab { font-size: 13pt; font-weight: bold; }
  .qr svg { width: 55mm; height: 55mm; margin: 4mm auto; display: block; }
  .table { font-size: 22pt; font-weight: bold; }
  .appel { margin-top: 2mm; font-size: 11pt; color: #1e9e4a; font-weight: bold; }
</style></head><body><div class="grille">${cartes}</div></body></html>`;
  }

  private message(reponse: unknown, defaut: string): string {
    return (reponse as { error?: { message?: string } })?.error?.message ?? defaut;
  }
}
