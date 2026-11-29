import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { catchError, of } from 'rxjs';

import { texteErreur } from '../../../core/erreurs/message-erreur';
import { EtatSource, SourceImport, VerificationFichier } from './imports.modeles';
import { ImportsService } from './imports.service';

/**
 * Page /administration/imports/sources (maquette IM3) : dossier, fichiers et colonnes attendus pour chaque source, et
 * dépôt d'un fichier — d'abord « vérifier sans enregistrer », puis « importer ce fichier ».
 */
@Component({
  selector: 'app-sources-imports',
  imports: [RouterLink],
  template: `
    <a routerLink="/administration/imports" class="text-sm font-semibold text-olive-700 hover:underline">← Journal des imports</a>
    <h1 class="mt-2 text-3xl font-bold text-olive-900">Sources et formats</h1>
    <p class="mt-1 max-w-3xl text-gray-600">Ce que chaque système externe doit déposer, et comment chaque ligne est contrôlée.</p>

    <div class="mt-5 flex flex-wrap gap-2" role="tablist">
      @for (etat of sources(); track etat.source) {
        <button type="button" role="tab" class="rounded-full border px-4 py-2 text-sm font-semibold" [attr.aria-selected]="choisie() === etat.source"
          [class]="choisie() === etat.source ? 'border-olive-700 bg-olive-700 text-white' : 'border-gray-300 text-gray-700 hover:border-olive-500'"
          (click)="changerSource(etat.source)">{{ etat.libelle }}</button>
      }
    </div>

    @if (etat(); as etat) {
      <div class="mt-6 grid gap-6 lg:grid-cols-5">
        <section class="rounded-2xl border border-gray-200 bg-white p-5 lg:col-span-3">
          <h2 class="text-lg font-bold text-olive-900">{{ etat.libelle }} — {{ etat.systeme }}</h2>
          <p class="mt-1 text-sm text-gray-600">Dossier <span class="font-mono">{{ etat.dossier }}/</span> · fichiers
            @for (nom of etat.fichiersAttendus; track nom; let dernier = $last) { <span class="font-mono">{{ nom }}</span>{{ dernier ? '' : ', ' }} }
            · {{ etat.libelleFrequence.toLowerCase() }}</p>
          <p class="mt-1 text-sm text-gray-600">{{ etat.source === 'METEO' || etat.source === 'MATURITE' ? 'CSV : séparateur « ; », UTF-8, une ligne d’entête.' : 'JSON : un tableau d’objets.' }}</p>
          <div class="mt-4 overflow-x-auto rounded-lg border border-gray-200">
            <table class="w-full text-left text-sm">
              <thead class="bg-gray-50 text-xs uppercase tracking-wide text-gray-500">
                <tr><th class="px-3 py-2 font-semibold">{{ etat.source === 'REFERENTIELS' ? 'Champ' : 'Colonne' }}</th><th class="px-3 py-2 font-semibold">Type</th><th class="px-3 py-2 font-semibold">Règle</th></tr>
              </thead>
              <tbody class="divide-y divide-gray-100">
                @for (colonne of etat.format; track colonne.nom) {
                  <tr><td class="px-3 py-2 font-mono text-xs font-semibold">{{ colonne.nom }}</td><td class="px-3 py-2">{{ colonne.type }}</td><td class="px-3 py-2 text-gray-700">{{ colonne.regle }}</td></tr>
                }
              </tbody>
            </table>
          </div>
        </section>

        <section class="flex flex-col gap-4 rounded-2xl border border-gray-200 bg-white p-5 lg:col-span-2">
          <h2 class="text-lg font-bold text-olive-900">Tester ou importer un fichier</h2>
          <label class="flex cursor-pointer flex-col items-center justify-center rounded-xl border-2 border-dashed border-gray-300 px-4 py-6 text-center text-sm text-gray-600 hover:border-olive-500">
            <input type="file" class="sr-only" [attr.accept]="etat.source === 'METEO' || etat.source === 'MATURITE' ? '.csv' : '.json'" (change)="choisirFichier($event)" />
            @if (fichier(); as choisi) { <span class="font-semibold text-gray-900">{{ choisi.name }}</span> <span class="text-xs">{{ (choisi.size / 1024).toFixed(1) }} Ko · changer</span> }
            @else { Déposer un fichier ou <span class="font-semibold text-olive-700">choisir un fichier</span> }
          </label>
          @if (verification(); as resultat) {
            @if (resultat.raisonRefusFichier) {
              <p class="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">Fichier refusé : {{ resultat.raisonRefusFichier }}</p>
            } @else {
              <p class="rounded-lg bg-white px-4 py-3 text-sm text-olive-900 shadow-sm">✓ Vérification : {{ resultat.lignesAcceptees }} ligne(s) conforme(s), {{ resultat.lignesRefusees }} refusée(s).</p>
              @for (refus of resultat.refus.slice(0, 5); track $index) {
                <p class="text-xs text-amber-800">Ligne {{ refus.ligne }} · {{ refus.champ }} « {{ refus.valeur }} » : {{ refus.raison }}</p>
              }
            }
          }
          @if (messageErreur(); as message) {
            <p role="alert" class="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">{{ message }}</p>
          }
          <div class="mt-auto flex flex-col gap-2">
            <button type="button" class="bouton-secondaire w-full" [disabled]="!fichier() || envoiEnCours()" (click)="verifier()">Vérifier sans enregistrer</button>
            <button type="button" class="bouton-principal w-full" [disabled]="!fichier() || envoiEnCours()" (click)="importer()">{{ envoiEnCours() ? 'Import…' : 'Importer ce fichier' }}</button>
          </div>
        </section>
      </div>
    }
  `,
})
export class SourcesImports {
  private readonly service = inject(ImportsService);
  private readonly router = inject(Router);
  readonly sources = toSignal(this.service.sources().pipe(catchError(() => of([] as EtatSource[]))), { initialValue: [] as EtatSource[] });
  readonly choisie = signal<SourceImport>('MATURITE');
  readonly etat = computed(() => this.sources().find((etat) => etat.source === this.choisie()) ?? null);
  readonly fichier = signal<File | null>(null);
  readonly verification = signal<VerificationFichier | null>(null);
  readonly messageErreur = signal<string | null>(null);
  readonly envoiEnCours = signal(false);

  changerSource(source: SourceImport): void {
    this.choisie.set(source);
    this.fichier.set(null);
    this.verification.set(null);
    this.messageErreur.set(null);
  }

  choisirFichier(evenement: Event): void {
    const champ = evenement.target as HTMLInputElement;
    this.fichier.set(champ.files?.[0] ?? null);
    this.verification.set(null);
    this.messageErreur.set(null);
  }

  verifier(): void {
    const fichier = this.fichier();
    if (!fichier) return;
    this.envoiEnCours.set(true);
    this.messageErreur.set(null);
    this.service.verifier(this.choisie(), fichier).subscribe({
      next: (resultat) => {
        this.envoiEnCours.set(false);
        this.verification.set(resultat);
      },
      error: (erreur: HttpErrorResponse) => {
        this.envoiEnCours.set(false);
        this.messageErreur.set(texteErreur(erreur));
      },
    });
  }

  importer(): void {
    const fichier = this.fichier();
    if (!fichier) return;
    this.envoiEnCours.set(true);
    this.messageErreur.set(null);
    this.service.importer(this.choisie(), fichier).subscribe({
      next: () => this.router.navigate(['/administration/imports']),
      error: (erreur: HttpErrorResponse) => {
        this.envoiEnCours.set(false);
        this.messageErreur.set(texteErreur(erreur));
      },
    });
  }
}
