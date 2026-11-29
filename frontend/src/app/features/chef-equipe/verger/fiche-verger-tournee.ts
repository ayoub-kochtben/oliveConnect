import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';

import { texteErreur } from '../../../core/erreurs/message-erreur';
import { CartePoint } from '../../../shared/carte/carte-point';
import { ChefEquipeService } from '../chef-equipe.service';
import { COULEURS_ETAT_VERGER, FicheVerger, tonnes } from '../chef-equipe.modeles';

/**
 * Page /chef-equipe/tournees/:id/vergers/:ordre (maquette CH4) : où se trouve le verger, qui appeler, ce qui est estimé
 * et les signalements encore ouverts (ravageur…), pour préparer la récolte sur place.
 */
@Component({
  selector: 'app-fiche-verger-tournee',
  imports: [DatePipe, RouterLink, CartePoint],
  template: `
    <a [routerLink]="['/chef-equipe/tournees', tourneeId]" class="text-sm font-semibold text-olive-700 hover:underline">← Tournée</a>
    @if (fiche(); as fiche) {
      <header class="mt-2">
        <h1 class="text-2xl font-bold text-olive-900 sm:text-3xl">{{ fiche.nom }}</h1>
        <p class="mt-1 text-gray-600"><span class="font-mono">{{ fiche.code }}</span> · demande <span class="font-mono">{{ fiche.numeroDemande }}</span> · {{ fiche.libelleType.toLowerCase() }}</p>
      </header>
      <div class="mt-5 grid gap-6 lg:grid-cols-2">
        <div class="space-y-3">
          @if (fiche.latitude !== null && fiche.longitude !== null) {
            <app-carte-point [latitude]="fiche.latitude" [longitude]="fiche.longitude" [libelle]="fiche.nom" />
            <a class="bouton-secondaire w-full py-2 text-sm" target="_blank" rel="noopener"
              [href]="'https://www.openstreetmap.org/directions?route=%3B' + fiche.latitude + '%2C' + fiche.longitude">Itinéraire ↗</a>
          } @else {
            <p class="rounded-lg bg-gray-50 px-4 py-3 text-sm text-gray-600">Position du verger non renseignée.</p>
          }
        </div>
        <div class="space-y-4">
          <section class="rounded-2xl border border-gray-200 bg-white p-5 text-sm">
            <dl class="space-y-2">
              <div class="flex justify-between gap-3"><dt class="text-gray-500">Agriculteur</dt><dd class="font-semibold">{{ fiche.nomAgriculteur }}</dd></div>
              @if (fiche.telephoneAgriculteur) {
                <div class="flex justify-between gap-3"><dt class="text-gray-500">Téléphone</dt>
                  <dd><a [href]="'tel:' + fiche.telephoneAgriculteur" class="font-semibold text-olive-700 hover:underline">📞 {{ fiche.telephoneAgriculteur }}</a></dd></div>
              }
              <div class="flex justify-between gap-3"><dt class="text-gray-500">Variété · superficie</dt><dd class="font-semibold">{{ fiche.nomVariete ?? '—' }} · {{ fiche.superficieHa }} ha</dd></div>
              <div class="flex justify-between gap-3"><dt class="text-gray-500">Arbres</dt><dd class="font-semibold">{{ fiche.nombreArbres }}</dd></div>
              <div class="flex justify-between gap-3"><dt class="text-gray-500">Maturité</dt><dd class="font-semibold">{{ fiche.niveauMaturite !== null ? fiche.niveauMaturite + ' %' : 'non mesurée' }}</dd></div>
              <div class="flex justify-between gap-3"><dt class="text-gray-500">État</dt>
                <dd><span class="rounded-full px-2.5 py-1 text-xs font-semibold" [class]="couleurs[fiche.statutRecolte]">{{ fiche.libelleStatutRecolte }}</span></dd></div>
              <div class="flex justify-between gap-3"><dt class="text-gray-500">Estimé</dt><dd class="font-semibold">{{ tonnes(fiche.quantiteEstimeeKg) }}</dd></div>
              @if (fiche.libelleDelegation) {
                <div class="flex justify-between gap-3"><dt class="text-gray-500">Délégation</dt><dd class="font-semibold">{{ fiche.libelleDelegation }}</dd></div>
              }
            </dl>
          </section>
          @for (signalement of fiche.signalements; track signalement.numero) {
            <p class="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
              <strong>Signalement non résolu</strong> · {{ signalement.libelleType }} ({{ signalement.dateCreation | date: 'dd/MM' }}) : « {{ signalement.description }} »
            </p>
          }
          @if (fiche.commentaireDemande) {
            <section class="rounded-2xl border border-gray-200 bg-white p-5 text-sm">
              <h2 class="font-semibold text-gray-900">Commentaire de l’agriculteur</h2>
              <p class="mt-1 text-gray-600">« {{ fiche.commentaireDemande }} »</p>
            </section>
          }
        </div>
      </div>
    } @else if (messageErreur(); as message) {
      <p role="alert" class="mt-4 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">{{ message }}</p>
    } @else {
      <p class="mt-4 text-gray-500">Chargement…</p>
    }
  `,
})
export class FicheVergerTournee {
  private readonly route = inject(ActivatedRoute);
  readonly tourneeId = this.route.snapshot.paramMap.get('id') ?? '';
  readonly couleurs = COULEURS_ETAT_VERGER;
  readonly tonnes = tonnes;
  readonly fiche = signal<FicheVerger | null>(null);
  readonly messageErreur = signal<string | null>(null);

  constructor() {
    inject(ChefEquipeService).ficheVerger(this.tourneeId, Number(this.route.snapshot.paramMap.get('ordre'))).subscribe({
      next: (fiche) => this.fiche.set(fiche),
      error: (erreur: HttpErrorResponse) => this.messageErreur.set(texteErreur(erreur)),
    });
  }
}
