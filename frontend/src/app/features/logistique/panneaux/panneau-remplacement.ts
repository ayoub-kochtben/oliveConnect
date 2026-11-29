import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, input, OnInit, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';

import { texteErreur } from '../../../core/erreurs/message-erreur';
import { PanneauLateral } from '../../../shared/ui/panneau-lateral';
import { ICONES_RESSOURCE, OptionsRemplacement } from '../logistique.modeles';
import { LogistiqueService } from '../logistique.service';

/**
 * Panneau « Remplacer une ressource » (maquette LG4) : ressources affectées à la tournée, remplaçantes libres ce jour-là
 * (même type), motif envoyé au chef d'équipe. Le responsable de collecte et le chef sont prévenus.
 */
@Component({
  selector: 'app-panneau-remplacement',
  imports: [DatePipe, FormsModule, PanneauLateral],
  template: `
    <app-panneau-lateral [titre]="'Tournée ' + (options()?.tournee?.numero ?? '…')"
      [sousTitre]="options() ? (options()!.tournee.date | date: 'EEEE d MMMM') + ' · ' + options()!.tournee.nomChefEquipe + ' → ' + options()!.tournee.nomPressoir : null"
      (fermer)="fermer.emit()">
      @if (options(); as options) {
        <h3 class="font-semibold text-gray-900">Ressources affectées</h3>
        <ul class="mt-2 divide-y divide-gray-100 rounded-lg border border-gray-200 text-sm">
          @for (affectation of options.tournee.affectations; track affectation.ressourceId) {
            <li class="flex items-center justify-between px-3 py-2" [class.bg-amber-50]="affectation.ressourceId === options.ancienne.ressourceId">
              <span>{{ icones[affectation.type] }} {{ affectation.code }} <span class="text-gray-500">· {{ affectation.nom }}</span></span>
              @if (affectation.ressourceId === options.ancienne.ressourceId) { <span class="rounded-full bg-red-100 px-2 py-0.5 text-xs font-semibold text-red-800">à remplacer</span> }
            </li>
          }
        </ul>

        <fieldset class="mt-5">
          <legend class="etiquette">Remplacer {{ options.ancienne.code }} par ({{ options.candidates.length }} libre(s) ce jour-là)</legend>
          <div class="mt-2 flex flex-wrap gap-2">
            @for (candidate of options.candidates; track candidate.id) {
              <button type="button" class="rounded-full border px-4 py-2 text-sm font-semibold" [attr.aria-pressed]="choisie() === candidate.id"
                [class]="choisie() === candidate.id ? 'border-olive-700 bg-olive-700 text-white' : 'border-gray-300 text-gray-700 hover:border-olive-500'"
                (click)="choisie.set(candidate.id)">{{ icones[candidate.type] }} {{ candidate.code }}{{ candidate.capaciteKg ? ' · ' + candidate.capaciteKg / 1000 + ' t' : '' }}</button>
            } @empty {
              <p class="text-sm text-amber-800">Aucune ressource de ce type n’est libre ce jour-là.</p>
            }
          </div>
        </fieldset>
        <div class="mt-5">
          <label for="motif-remplacement" class="etiquette">Motif (envoyé au chef d’équipe)</label>
          <input id="motif-remplacement" type="text" maxlength="300" class="champ-saisie mt-1" [ngModel]="motif()" (ngModelChange)="motif.set($event)" placeholder="Panne de {{ options.ancienne.code }}" />
        </div>
        <p class="mt-4 rounded-lg bg-olive-50 px-4 py-3 text-sm text-gray-700">Prévenus : {{ options.tournee.nomChefEquipe }} (chef d’équipe) et les responsables de collecte. Le changement est ajouté à l’historique de la tournée.</p>
        @if (messageErreur(); as message) {
          <p role="alert" class="mt-4 rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">{{ message }}</p>
        }
        <button type="button" class="bouton-principal mt-5 w-full" [disabled]="!choisie() || !motif().trim() || envoiEnCours()" (click)="remplacer()">
          {{ envoiEnCours() ? 'Remplacement…' : 'Remplacer ' + options.ancienne.code }}
        </button>
      } @else if (messageErreur(); as message) {
        <p role="alert" class="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">{{ message }}</p>
      } @else {
        <p class="text-gray-500">Chargement…</p>
      }
    </app-panneau-lateral>
  `,
})
export class PanneauRemplacement implements OnInit {
  private readonly service = inject(LogistiqueService);
  readonly tourneeId = input.required<string>();
  readonly ressourceId = input.required<string>();
  readonly fermer = output<void>();
  readonly remplace = output<string>();
  readonly icones = ICONES_RESSOURCE;

  readonly options = signal<OptionsRemplacement | null>(null);
  readonly choisie = signal<string | null>(null);
  readonly motif = signal('');
  readonly envoiEnCours = signal(false);
  readonly messageErreur = signal<string | null>(null);

  ngOnInit(): void {
    this.service.optionsRemplacement(this.tourneeId(), this.ressourceId()).subscribe({
      next: (options) => this.options.set(options),
      error: (erreur: HttpErrorResponse) => this.messageErreur.set(texteErreur(erreur)),
    });
  }

  remplacer(): void {
    const options = this.options();
    if (!options || !this.choisie()) return;
    this.envoiEnCours.set(true);
    this.messageErreur.set(null);
    const nouvelle = options.candidates.find((candidate) => candidate.id === this.choisie());
    this.service.remplacer(this.tourneeId(), this.ressourceId(), this.choisie()!, this.motif().trim()).subscribe({
      next: () => this.remplace.emit(`${options.ancienne.code} remplacé par ${nouvelle?.code} dans ${options.tournee.numero}.`),
      error: (erreur: HttpErrorResponse) => {
        this.envoiEnCours.set(false);
        this.messageErreur.set(texteErreur(erreur));
      },
    });
  }
}
