import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { catchError, of } from 'rxjs';

import { erreursParChamp, texteErreur } from '../../../core/erreurs/message-erreur';
import { ChefEquipeService } from '../chef-equipe.service';
import { ICONES_RESSOURCE, Tournee, TYPES_PROBLEME, TypeProbleme } from '../chef-equipe.modeles';

/**
 * Page /chef-equipe/signaler (maquette CH5) : panne, ressource absente, accès impossible… sur une tournée du jour.
 * Un problème de ressource prévient le responsable logistique et la collecte ; les autres, la collecte.
 */
@Component({
  selector: 'app-signaler-probleme',
  imports: [FormsModule],
  template: `
    <h1 class="text-2xl font-bold text-olive-900 sm:text-3xl">Signaler un problème</h1>
    @if (tournees() === null) {
      <p class="mt-4 text-gray-500">Chargement…</p>
    } @else if (tournees()!.length === 0) {
      <p class="mt-5 rounded-2xl border border-gray-200 bg-white p-5 text-gray-600">Aucune tournée aujourd’hui : rien à signaler sur le terrain.</p>
    } @else {
      <form class="mt-5 max-w-xl space-y-5" (ngSubmit)="envoyer()">
        <div>
          <label for="tournee" class="etiquette">Tournée</label>
          <select id="tournee" name="tournee" class="champ-saisie mt-1" [ngModel]="tourneeId()" (ngModelChange)="tourneeChoisie.set($event)">
            @for (tournee of tournees(); track tournee.id) { <option [value]="tournee.id">{{ tournee.numero }} · aujourd’hui · {{ tournee.libelleStatut.toLowerCase() }}</option> }
          </select>
        </div>
        <fieldset>
          <legend class="etiquette">Type de problème</legend>
          <div class="mt-2 flex flex-wrap gap-2">
            @for (choix of types; track choix.code) {
              <button type="button" class="rounded-full border px-4 py-2 text-sm font-semibold" [attr.aria-pressed]="type() === choix.code"
                [class]="type() === choix.code ? 'border-olive-700 bg-olive-700 text-white' : 'border-gray-300 text-gray-700 hover:border-olive-500'"
                (click)="type.set(choix.code)">{{ choix.libelle }}</button>
            }
          </div>
          @if (erreurs()['type']; as message) { <p class="message-champ mt-1">{{ message }}</p> }
        </fieldset>
        @if (tournee(); as tournee) {
          <div>
            <label for="ressource" class="etiquette">Ressource concernée @if (!ressourceObligatoire()) { <span class="font-normal text-gray-500">(facultatif)</span> }</label>
            <select id="ressource" name="ressource" class="champ-saisie mt-1" [class.en-erreur]="!!erreurs()['ressourceId']" [ngModel]="ressourceId()" (ngModelChange)="ressourceId.set($event)">
              <option value="">Aucune</option>
              @for (ressource of tournee.affectations; track ressource.ressourceId) {
                <option [value]="ressource.ressourceId">{{ icones[ressource.type] }} {{ ressource.code }} · {{ ressource.nom }}</option>
              }
            </select>
            @if (erreurs()['ressourceId']; as message) { <p class="message-champ mt-1">{{ message }}</p> }
          </div>
          <div>
            <label for="verger" class="etiquette">Verger concerné <span class="font-normal text-gray-500">(facultatif)</span></label>
            <select id="verger" name="verger" class="champ-saisie mt-1" [ngModel]="ordreEtape()" (ngModelChange)="ordreEtape.set($event)">
              <option [ngValue]="null">Aucun</option>
              @for (etape of tournee.etapes; track etape.ordre) { <option [ngValue]="etape.ordre">{{ etape.nomVerger }}</option> }
            </select>
          </div>
        }
        <div>
          <label for="description" class="etiquette">Description</label>
          <textarea id="description" name="description" rows="3" maxlength="500" class="champ-saisie mt-1" [class.en-erreur]="!!erreurs()['description']"
            placeholder="Tracteur en panne au verger Nord, embrayage." [ngModel]="description()" (ngModelChange)="description.set($event)"></textarea>
          @if (erreurs()['description']; as message) { <p class="message-champ mt-1">{{ message }}</p> }
        </div>
        <p class="rounded-lg bg-olive-50 px-4 py-3 text-sm text-gray-700">
          {{ ressourceObligatoire() ? 'Prévenus immédiatement : responsable logistique (pour remplacer la ressource) et responsables de collecte.' : 'Prévenus immédiatement : responsables de collecte.' }}
        </p>
        @if (messageErreur(); as message) {
          <p role="alert" class="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">{{ message }}</p>
        }
        <button type="submit" class="bouton-principal w-full sm:w-auto" [disabled]="envoiEnCours() || !type()">{{ envoiEnCours() ? 'Envoi…' : 'Envoyer le signalement' }}</button>
      </form>
    }
  `,
})
export class SignalerProbleme {
  private readonly service = inject(ChefEquipeService);
  private readonly router = inject(Router);
  readonly icones = ICONES_RESSOURCE;
  readonly types = TYPES_PROBLEME;
  private readonly demandee = inject(ActivatedRoute).snapshot.queryParamMap.get('tournee');

  readonly tournees = toSignal(this.service.tournees('AUJOURDHUI').pipe(catchError(() => of([] as Tournee[] | null))), { initialValue: null as Tournee[] | null });
  readonly tourneeChoisie = signal<string | null>(null);
  readonly tourneeId = computed(() => this.tourneeChoisie() ?? this.demandee ?? this.tournees()?.find((tournee) => tournee.statut !== 'CLOTUREE')?.id ?? '');
  readonly tournee = computed(() => this.tournees()?.find((tournee) => tournee.id === this.tourneeId()) ?? null);
  readonly type = signal<TypeProbleme | null>(null);
  readonly ressourceId = signal('');
  readonly ordreEtape = signal<number | null>(null);
  readonly description = signal('');
  readonly ressourceObligatoire = computed(() => TYPES_PROBLEME.find((choix) => choix.code === this.type())?.ressource ?? false);
  readonly erreurs = signal<Record<string, string>>({});
  readonly messageErreur = signal<string | null>(null);
  readonly envoiEnCours = signal(false);

  envoyer(): void {
    const type = this.type();
    if (!type) return;
    this.envoiEnCours.set(true);
    this.erreurs.set({});
    this.messageErreur.set(null);
    this.service.signaler(this.tourneeId(), {
      type, ressourceId: this.ressourceId() || null, ordreEtape: this.ordreEtape(), description: this.description().trim(),
    }).subscribe({
      next: () => this.router.navigate(['/chef-equipe/tournees', this.tourneeId()]),
      error: (erreur: HttpErrorResponse) => {
        this.envoiEnCours.set(false);
        this.erreurs.set(erreursParChamp(erreur));
        this.messageErreur.set(texteErreur(erreur));
      },
    });
  }
}
