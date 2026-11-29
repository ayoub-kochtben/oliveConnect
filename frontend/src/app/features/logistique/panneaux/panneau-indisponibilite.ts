import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, OnInit, output, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { catchError, debounceTime, map, of, switchMap } from 'rxjs';

import { erreursParChamp, texteErreur } from '../../../core/erreurs/message-erreur';
import { PanneauLateral } from '../../../shared/ui/panneau-lateral';
import { ICONES_RESSOURCE, jour, LigneCalendrier, MotifIndisponibilite, MOTIFS, VerificationIndisponibilite } from '../logistique.modeles';
import { LogistiqueService } from '../logistique.service';

/**
 * Panneau « Nouvelle indisponibilité » (maquette LG3) : ressource, période, motif. Pendant la saisie, le serveur vérifie
 * la période et renvoie les tournées qui utilisent déjà la ressource : on peut alors enregistrer puis la remplacer.
 */
@Component({
  selector: 'app-panneau-indisponibilite',
  imports: [DatePipe, FormsModule, PanneauLateral],
  template: `
    <app-panneau-lateral titre="Nouvelle indisponibilité" sousTitre="Panne, révision, congé : la ressource n’est plus proposée à la planification ces jours-là." (fermer)="fermer.emit()">
      <div class="space-y-5">
        <div>
          <label for="ressource-indisponible" class="etiquette">Ressource</label>
          <select id="ressource-indisponible" class="champ-saisie mt-1" [class.en-erreur]="!!erreurs()['ressourceId']" [ngModel]="ressourceId()" (ngModelChange)="ressourceId.set($event)">
            <option value="">Choisir…</option>
            @for (ligne of ressources(); track ligne.ressourceId) {
              <option [value]="ligne.ressourceId">{{ icones[ligne.type] }} {{ ligne.code }} · {{ ligne.nom }}</option>
            }
          </select>
          @if (erreurs()['ressourceId']; as message) { <p class="message-champ mt-1">{{ message }}</p> }
        </div>
        <div class="grid grid-cols-2 gap-4">
          <div>
            <label for="debut-indisponibilite" class="etiquette">Du</label>
            <input id="debut-indisponibilite" type="date" class="champ-saisie mt-1" [class.en-erreur]="!!erreurs()['debut']" [min]="aujourdhui" [ngModel]="debut()" (ngModelChange)="debut.set($event)" />
          </div>
          <div>
            <label for="fin-indisponibilite" class="etiquette">Au (inclus)</label>
            <input id="fin-indisponibilite" type="date" class="champ-saisie mt-1" [class.en-erreur]="!!erreurs()['fin']" [min]="debut()" [ngModel]="fin()" (ngModelChange)="fin.set($event)" />
          </div>
        </div>
        @if (erreurs()['debut'] || erreurs()['fin']) { <p class="message-champ -mt-3">{{ erreurs()['debut'] ?? erreurs()['fin'] }}</p> }
        <fieldset>
          <legend class="etiquette">Motif</legend>
          <div class="mt-2 flex flex-wrap gap-2">
            @for (choix of motifs; track choix.code) {
              <button type="button" class="rounded-full border px-4 py-2 text-sm font-semibold" [attr.aria-pressed]="motif() === choix.code"
                [class]="motif() === choix.code ? 'border-olive-700 bg-olive-700 text-white' : 'border-gray-300 text-gray-700 hover:border-olive-500'"
                (click)="motif.set(choix.code)">{{ choix.libelle }}</button>
            }
          </div>
        </fieldset>
        <div>
          <label for="detail-indisponibilite" class="etiquette">Détail <span class="font-normal text-gray-500">(facultatif)</span></label>
          <input id="detail-indisponibilite" type="text" maxlength="300" class="champ-saisie mt-1" placeholder="Boîte de vitesses, garage Sfax…" [ngModel]="detail()" (ngModelChange)="detail.set($event)" />
        </div>

        @for (tournee of (verification()?.tournees ?? []); track tournee.id) {
          <p class="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">
            <strong>Conflit</strong> : la ressource est affectée à la tournée <span class="font-mono">{{ tournee.numero }}</span> du {{ tournee.date | date: 'EEEE d' }} ({{ tournee.nomChefEquipe }}).
            Enregistrez puis remplacez-la, sinon la tournée part sans elle.
          </p>
        }
        @if (messageErreur(); as message) {
          <p role="alert" class="rounded-lg border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800">{{ message }}</p>
        }
        <button type="button" class="bouton-principal w-full" [disabled]="!complet() || envoiEnCours()" (click)="enregistrer()">
          {{ envoiEnCours() ? 'Enregistrement…' : 'Enregistrer l’indisponibilité' }}
        </button>
      </div>
    </app-panneau-lateral>
  `,
})
export class PanneauIndisponibilite implements OnInit {
  private readonly service = inject(LogistiqueService);
  readonly ressources = input.required<LigneCalendrier[]>();
  readonly ressourceInitiale = input<string | null>(null);
  readonly dateInitiale = input<string | null>(null);
  readonly fermer = output<void>();
  /** Émis après l'enregistrement : identifiants des tournées concernées (à remplacer). */
  readonly enregistree = output<{ ressourceId: string; tourneeIds: string[] }>();
  readonly icones = ICONES_RESSOURCE;
  readonly motifs = MOTIFS;
  readonly aujourdhui = jour();

  readonly ressourceId = signal('');
  readonly debut = signal(jour());
  readonly fin = signal(jour());
  readonly motif = signal<MotifIndisponibilite | null>('PANNE');
  readonly detail = signal('');
  readonly erreurs = signal<Record<string, string>>({});
  readonly messageErreur = signal<string | null>(null);
  readonly envoiEnCours = signal(false);

  private readonly requete = computed(() => ({
    ressourceId: this.ressourceId(), debut: this.debut(), fin: this.fin(), motif: this.motif(), detail: this.detail().trim() || null,
  }));
  readonly complet = computed(() => !!this.ressourceId() && !!this.debut() && !!this.fin() && !!this.motif());

  /** Contrôle par le serveur à chaque changement (tournées concernées, chevauchement). */
  readonly verification = toSignal(
    toObservable(this.requete).pipe(
      debounceTime(250),
      switchMap((requete) => !requete.ressourceId || !requete.debut || !requete.fin ? of(null)
        : this.service.verifierIndisponibilite(requete).pipe(
          map((resultat) => {
            this.erreurs.set(resultat.erreurs);
            return resultat;
          }),
          catchError(() => of(null as VerificationIndisponibilite | null)))),
    ),
    { initialValue: null as VerificationIndisponibilite | null },
  );

  ngOnInit(): void {
    if (this.ressourceInitiale()) this.ressourceId.set(this.ressourceInitiale()!);
    if (this.dateInitiale()) {
      this.debut.set(this.dateInitiale()!);
      this.fin.set(this.dateInitiale()!);
    }
  }

  enregistrer(): void {
    this.envoiEnCours.set(true);
    this.messageErreur.set(null);
    this.service.declarerIndisponibilite(this.requete()).subscribe({
      next: (periode) => this.enregistree.emit({ ressourceId: periode.ressourceId, tourneeIds: periode.tournees.map((tournee) => tournee.id) }),
      error: (erreur: HttpErrorResponse) => {
        this.envoiEnCours.set(false);
        this.erreurs.set(erreursParChamp(erreur));
        this.messageErreur.set(texteErreur(erreur));
      },
    });
  }
}
