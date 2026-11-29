import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';

import { texteErreur } from '../../../core/erreurs/message-erreur';
import { PanneauLateral } from '../../../shared/ui/panneau-lateral';
import { ATraiter, jour } from '../logistique.modeles';
import { LogistiqueService } from '../logistique.service';

/**
 * Panneau « Traiter un problème » signalé par un chef d'équipe : réponse envoyée au chef et, pour une panne, période
 * d'indisponibilité jusqu'au jour indiqué. Le bouton « Remplacer » ouvre le remplacement de la ressource.
 */
@Component({
  selector: 'app-panneau-probleme',
  imports: [FormsModule, PanneauLateral],
  template: `
    <app-panneau-lateral [titre]="element().titre" [sousTitre]="element().detail" (fermer)="fermer.emit()">
      <div class="space-y-5">
        <div>
          <label for="reponse-probleme" class="etiquette">Réponse au chef d’équipe</label>
          <input id="reponse-probleme" type="text" maxlength="300" class="champ-saisie mt-1" placeholder="Garage prévenu, benne de rechange en route…"
            [ngModel]="reponse()" (ngModelChange)="reponse.set($event)" />
        </div>
        @if (element().ressourceId) {
          <label class="flex items-center gap-3 text-sm font-semibold text-gray-700">
            <input type="checkbox" class="h-5 w-5 accent-olive-700" [ngModel]="declarerPanne()" (ngModelChange)="declarerPanne.set($event)" />
            Rendre la ressource indisponible jusqu’au
          </label>
          @if (declarerPanne()) {
            <input type="date" class="champ-saisie" aria-label="Dernier jour d’indisponibilité" [min]="aujourdhui" [ngModel]="jusquAu()" (ngModelChange)="jusquAu.set($event)" />
          }
        }
        @if (messageErreur(); as message) {
          <p role="alert" class="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">{{ message }}</p>
        }
        <div class="flex flex-col gap-3">
          <button type="button" class="bouton-principal w-full" [disabled]="envoiEnCours()" (click)="traiter()">{{ envoiEnCours() ? 'Envoi…' : 'Marquer traité' }}</button>
          @if (element().ressourceId && element().tourneeId) {
            <button type="button" class="bouton-secondaire w-full" (click)="remplacer.emit()">Remplacer la ressource dans la tournée</button>
          }
        </div>
      </div>
    </app-panneau-lateral>
  `,
})
export class PanneauProbleme {
  private readonly service = inject(LogistiqueService);
  readonly element = input.required<ATraiter>();
  readonly fermer = output<void>();
  readonly traite = output<string>();
  readonly remplacer = output<void>();
  readonly aujourdhui = jour();

  readonly reponse = signal('');
  readonly declarerPanne = signal(true);
  readonly jusquAu = signal(jour(2));
  readonly envoiEnCours = signal(false);
  readonly messageErreur = signal<string | null>(null);

  traiter(): void {
    const element = this.element();
    this.envoiEnCours.set(true);
    this.messageErreur.set(null);
    this.service.traiterProbleme(element.tourneeId!, element.problemeIdentifiant!, this.reponse().trim() || null,
      element.ressourceId && this.declarerPanne() ? this.jusquAu() : null).subscribe({
      next: () => this.traite.emit(`${element.titre} : traité, le chef d’équipe est prévenu.`),
      error: (erreur: HttpErrorResponse) => {
        this.envoiEnCours.set(false);
        this.messageErreur.set(texteErreur(erreur));
      },
    });
  }
}
