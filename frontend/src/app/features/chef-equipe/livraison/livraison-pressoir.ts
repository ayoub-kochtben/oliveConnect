import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';

import { texteErreur } from '../../../core/erreurs/message-erreur';
import { ChefEquipeService } from '../chef-equipe.service';
import { Tournee, tonnes } from '../chef-equipe.modeles';

/**
 * Page /chef-equipe/tournees/:id/livraison (maquette CH6) : récapitulatif récolté / estimé, avertissement si les bennes
 * débordent, puis départ vers le pressoir (la tournée devient « livrée » et le pressoir est prévenu).
 * Le serveur refuse la livraison tant qu'un verger n'est pas « récolté ».
 */
@Component({
  selector: 'app-livraison-pressoir',
  imports: [RouterLink],
  template: `
    <a [routerLink]="['/chef-equipe/tournees', tourneeId]" class="text-sm font-semibold text-olive-700 hover:underline">← Tournée</a>
    @if (tournee(); as tournee) {
      <header class="mt-2">
        <h1 class="text-2xl font-bold text-olive-900 sm:text-3xl">Livrer au pressoir</h1>
        <p class="mt-1 text-gray-600">Tournée <span class="font-mono">{{ tournee.numero }}</span> → {{ tournee.nomPressoir }}</p>
      </header>
      <div class="mt-5 max-w-2xl space-y-4">
        <section class="overflow-hidden rounded-2xl border border-gray-200 bg-white">
          <h2 class="border-b border-gray-100 px-5 py-3 font-semibold text-gray-900">Récapitulatif</h2>
          <table class="w-full text-left text-sm">
            <thead class="bg-gray-50 text-xs uppercase tracking-wide text-gray-500">
              <tr><th class="px-4 py-2.5 font-semibold">Verger</th><th class="px-4 py-2.5 text-right font-semibold">Estimé</th><th class="px-4 py-2.5 text-right font-semibold">Récolté</th></tr>
            </thead>
            <tbody class="divide-y divide-gray-100">
              @for (etape of tournee.etapes; track etape.ordre) {
                <tr [class.text-gray-400]="etape.retiree">
                  <td class="px-4 py-2.5">{{ etape.nomVerger }}@if (etape.retiree) { <span class="text-xs"> (retiré)</span> }
                    @else if (etape.statutVerger !== 'RECOLTE') { <span class="ml-1 rounded-full bg-amber-100 px-2 py-0.5 text-xs font-semibold text-amber-800">pas récolté</span> }</td>
                  <td class="px-4 py-2.5 text-right whitespace-nowrap">{{ etape.quantiteEstimeeKg.toLocaleString('fr-FR') }} kg</td>
                  <td class="px-4 py-2.5 text-right whitespace-nowrap">{{ etape.quantiteRecolteeKg === null ? '—' : etape.quantiteRecolteeKg.toLocaleString('fr-FR') + ' kg' }}</td>
                </tr>
              }
              <tr class="font-semibold"><td class="px-4 py-2.5">Total</td>
                <td class="px-4 py-2.5 text-right whitespace-nowrap">{{ tournee.quantiteEstimeeKg.toLocaleString('fr-FR') }} kg</td>
                <td class="px-4 py-2.5 text-right whitespace-nowrap">{{ tournee.quantiteRecolteeKg.toLocaleString('fr-FR') }} kg</td></tr>
            </tbody>
          </table>
        </section>

        @if (depassement() > 0) {
          <p class="rounded-lg bg-amber-50 px-4 py-3 text-sm text-amber-800">
            {{ depassement().toLocaleString('fr-FR') }} kg dépassent la capacité des bennes ({{ tonnes(tournee.capaciteBennesKg) }}) : prévenez le pressoir, une benne sera reçue pleine.
          </p>
        }
        @if (nonRecoltes().length > 0) {
          <p class="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
            Chaque verger doit être « récolté » avant la livraison : {{ nonRecoltes().join(', ') }}.
            <a [routerLink]="['/chef-equipe/tournees', tournee.id]" class="font-semibold underline">Compléter la saisie</a>
          </p>
        }
        @if (messageErreur(); as message) {
          <p role="alert" class="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">{{ message }}</p>
        }
        <button type="button" class="bouton-principal w-full" [disabled]="envoiEnCours() || nonRecoltes().length > 0 || tournee.statut !== 'EN_COURS'" (click)="livrer()">
          {{ envoiEnCours() ? 'Envoi…' : 'Confirmer le départ vers le pressoir' }}
        </button>
        <p class="text-center text-xs text-gray-500">La tournée devient « livrée » et le pressoir est prévenu.</p>
      </div>
    } @else if (messageErreur(); as message) {
      <p role="alert" class="mt-4 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">{{ message }}</p>
    } @else {
      <p class="mt-4 text-gray-500">Chargement…</p>
    }
  `,
})
export class LivraisonPressoir {
  private readonly service = inject(ChefEquipeService);
  private readonly router = inject(Router);
  readonly tourneeId = inject(ActivatedRoute).snapshot.paramMap.get('id') ?? '';
  readonly tonnes = tonnes;
  readonly tournee = signal<Tournee | null>(null);
  readonly messageErreur = signal<string | null>(null);
  readonly envoiEnCours = signal(false);

  readonly depassement = computed(() => {
    const tournee = this.tournee();
    return tournee && tournee.capaciteBennesKg > 0 ? tournee.quantiteRecolteeKg - tournee.capaciteBennesKg : 0;
  });
  readonly nonRecoltes = computed(() => (this.tournee()?.etapes ?? [])
    .filter((etape) => !etape.retiree && etape.statutVerger !== 'RECOLTE').map((etape) => etape.nomVerger));

  constructor() {
    this.service.tournee(this.tourneeId).subscribe({
      next: (tournee) => this.tournee.set(tournee),
      error: (erreur: HttpErrorResponse) => this.messageErreur.set(texteErreur(erreur)),
    });
  }

  livrer(): void {
    this.envoiEnCours.set(true);
    this.messageErreur.set(null);
    this.service.livrer(this.tourneeId).subscribe({
      next: () => this.router.navigate(['/chef-equipe']),
      error: (erreur: HttpErrorResponse) => {
        this.envoiEnCours.set(false);
        this.messageErreur.set(texteErreur(erreur));
      },
    });
  }
}
