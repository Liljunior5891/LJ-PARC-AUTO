import { Injectable, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { ExamenDetail, ExamenRequete, StructureEtablissement } from '../../../core/models/examen';
import { ExamenService } from '../../../core/services/examen.service';

/** L'examen ouvert et ses reglages : lecture, saisie et enregistrement. */
@Injectable()
export class ExamenEdite {
  private readonly service = inject(ExamenService);
  private readonly router = inject(Router);

  readonly detail = signal<ExamenDetail | null>(null);
  readonly structure = signal<StructureEtablissement | null>(null);
  readonly erreur = signal<string | null>(null);
  readonly succes = signal<string | null>(null);
  readonly enCours = signal(false);
  f: ExamenRequete & { debutLocal: string; finLocal: string } = this.vide(0);
  readonly classesChoisies = signal<Set<number>>(new Set());
  readonly nouveau = computed(() => !this.detail());
  readonly modifiable = computed(() => !this.detail() || this.detail()!.resume.peutModifier);
  readonly figees = computed(() => !!this.detail()?.questionsFigees || this.detail()?.resume.statut === 'CLOS');
  readonly totalPoints = computed(() => (this.detail()?.questions ?? []).reduce((s, q) => s + Number(q.points), 0));
  readonly periodes = computed(() => (this.structure()?.annees ?? []).flatMap((a) => a.periodes.map((p) => ({ ...p, annee: a.libelle }))));

  charger(id: number): void {
    this.service.examen(id).subscribe({
      next: (d) => {
        this.appliquer(d);
        this.chargerStructure(d.resume.etablissementId);
      },
      error: (e) => this.erreur.set(e?.error?.message ?? 'Examen introuvable.')
    });
  }

  chargerStructure(etablissementId: number): void {
    this.service.structure(etablissementId).subscribe({ next: (s) => this.structure.set(s) });
  }

  appliquer(d: ExamenDetail): void {
    this.detail.set(d);
    const r = d.resume;
    this.f = {
      etablissementId: r.etablissementId, matiereId: r.matiereId, periodeId: r.periodeId ?? null, classes: r.classes.map((c) => c.id),
      titre: r.titre, consignes: d.consignes ?? '', type: r.type, debut: r.debut, fin: r.fin, dureeMinutes: r.dureeMinutes,
      noteSur: r.noteSur, coefficient: d.coefficient, codeAcces: d.codeAcces ?? '', melangerQuestions: d.melangerQuestions,
      melangerReponses: d.melangerReponses, retourArriere: d.retourArriere, pleinEcran: d.pleinEcran, bloquerCopier: d.bloquerCopier,
      filigrane: d.filigrane, reactionSortie: d.reactionSortie, sortiesTolerees: d.sortiesTolerees, camera: d.camera,
      cameraIntervalleSecondes: d.cameraIntervalleSecondes, tiersTempsPourcent: d.tiersTempsPourcent,
      entreeQr: d.entreeQr, anonymat: d.anonymat, doubleCorrection: d.doubleCorrection, ecartArbitrage: d.ecartArbitrage,
      certificat: d.certificat, seuilCertificat: d.seuilCertificat ?? null, intituleCertificat: d.intituleCertificat ?? '',
      inscriptionPublique: d.inscriptionPublique, fraisInscription: d.fraisInscription ?? 0, placesMax: d.placesMax ?? null,
      debutLocal: this.versLocal(r.debut), finLocal: this.versLocal(r.fin)
    };
    this.classesChoisies.set(new Set(this.f.classes));
  }

  basculerClasse(id: number): void {
    this.classesChoisies.update((s) => {
      const n = new Set(s);
      if (n.has(id)) {
        n.delete(id);
      } else {
        n.add(id);
      }
      return n;
    });
  }

  genererCode(): void {
    this.service.codeAcces().subscribe({ next: (r) => (this.f.codeAcces = r.code) });
  }

  enregistrer(): void {
    if (this.enCours()) {
      return;
    }
    if (!this.f.matiereId || (!this.classesChoisies().size && !this.f.inscriptionPublique) || !this.f.debutLocal || !this.f.finLocal) {
      this.erreur.set('Choisissez la matiere, au moins une classe, et la fenetre de passation.');
      return;
    }
    const { debutLocal, finLocal, ...reste } = this.f;
    const requete: ExamenRequete = {
      ...reste, classes: [...this.classesChoisies()], debut: new Date(debutLocal).toISOString(), fin: new Date(finLocal).toISOString(),
      dureeMinutes: Number(this.f.dureeMinutes), noteSur: Number(this.f.noteSur), coefficient: Number(this.f.coefficient),
      sortiesTolerees: Number(this.f.sortiesTolerees), tiersTempsPourcent: Number(this.f.tiersTempsPourcent),
      cameraIntervalleSecondes: Number(this.f.cameraIntervalleSecondes), ecartArbitrage: Number(this.f.ecartArbitrage),
      seuilCertificat: this.f.seuilCertificat === null || (this.f.seuilCertificat as unknown) === '' ? null : Number(this.f.seuilCertificat),
      fraisInscription: Number(this.f.fraisInscription) || 0,
      placesMax: this.f.placesMax === null || (this.f.placesMax as unknown) === '' ? null : Number(this.f.placesMax),
      inscriptionPublique: this.f.type === 'CONCOURS' && this.f.inscriptionPublique
    };
    this.enCours.set(true);
    this.erreur.set(null);
    const id = this.detail()?.resume.id ?? null;
    this.service.enregistrerExamen(id, requete).subscribe({
      next: (d) => {
        this.enCours.set(false);
        this.appliquer(d);
        this.succes.set(id ? 'Reglages enregistres.' : 'Examen cree : ajoutez maintenant ses questions.');
        if (!id) {
          this.router.navigate(['/examen/examens', d.resume.id], { replaceUrl: true });
        }
      },
      error: (e) => {
        this.enCours.set(false);
        this.erreur.set(e?.error?.message ?? 'Enregistrement impossible.');
      }
    });
  }

  /** Date ISO vers la valeur d'un champ datetime-local (heure de l'appareil). */
  private versLocal(iso: string): string {
    const d = new Date(iso);
    const z = (n: number) => String(n).padStart(2, '0');
    return `${d.getFullYear()}-${z(d.getMonth() + 1)}-${z(d.getDate())}T${z(d.getHours())}:${z(d.getMinutes())}`;
  }

  vide(etablissementId: number): ExamenRequete & { debutLocal: string; finLocal: string } {
    const debut = new Date(Date.now() + 24 * 3600_000);
    debut.setHours(8, 0, 0, 0);
    const fin = new Date(debut.getTime() + 4 * 3600_000);
    return {
      etablissementId, matiereId: null, periodeId: null, classes: [], titre: '', consignes: '', type: 'EXAMEN',
      debut: debut.toISOString(), fin: fin.toISOString(), dureeMinutes: 60, noteSur: 20, coefficient: 1, codeAcces: '',
      melangerQuestions: true, melangerReponses: true, retourArriere: true, pleinEcran: true, bloquerCopier: true, filigrane: true,
      reactionSortie: 'AVERTIR', sortiesTolerees: 3, camera: false, cameraIntervalleSecondes: 60, tiersTempsPourcent: 33,
      entreeQr: false, anonymat: false, doubleCorrection: false, ecartArbitrage: 2,
      certificat: false, seuilCertificat: null, intituleCertificat: '', inscriptionPublique: false, fraisInscription: 0, placesMax: null,
      debutLocal: this.versLocal(debut.toISOString()), finLocal: this.versLocal(fin.toISOString())
    };
  }
}
