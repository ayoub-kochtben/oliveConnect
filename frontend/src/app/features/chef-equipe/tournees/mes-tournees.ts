import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { catchError, of, switchMap } from 'rxjs';

import { ChefEquipeService } from '../chef-equipe.service';
import { COULEURS_STATUT_TOURNEE, etapesActives, Periode, Tournee, tonnes } from '../chef-equipe.modeles';

/** Page /chef-equipe/tournees (maquette CH7) : tournées à venir et terminées (récolté, annulées avec leur motif). */
@Component({
  selector: 'app-mes-tournees',
  imports: [DatePipe, RouterLink],
  template: `
    <h1 class="text-2xl font-bold text-olive-900 sm:text-3xl">Mes tournées</h1>
    <div class="mt-5 grid max-w-md grid-cols-2 gap-1 rounded-xl bg-gray-100 p-1" role="tablist">
      @for (onglet of onglets; track onglet.code) {
        <button type="button" role="tab" class="rounded-lg py-2 text-sm font-semibold" [attr.aria-selected]="periode() === onglet.code"
          [class]="periode() === onglet.code ? 'bg-white text-olive-900 shadow-sm' : 'text-gray-600'" (click)="periode.set(onglet.code)">{{ onglet.libelle }}</button>
      }
    </div>
    <div class="mt-5 grid gap-4 md:grid-cols-2">
      @for (tournee of tournees(); track tournee.id) {
        <a [routerLink]="['/chef-equipe/tournees', tournee.id]" class="rounded-2xl border border-gray-200 bg-white p-5 hover:border-olive-500">
          <div class="flex items-start justify-between gap-3">
            <p class="font-bold text-gray-900">{{ tournee.date | date: 'EEE d MMM' }} · <span class="font-mono">{{ tournee.numero }}</span></p>
            <span class="rounded-full px-2.5 py-1 text-xs font-semibold whitespace-nowrap" [class]="couleurs[tournee.statut]">{{ tournee.libelleStatut }}</span>
          </div>
          <p class="mt-1 text-sm text-gray-600">{{ etapesActives(tournee).length }} verger(s) · {{ tonnes(tournee.quantiteEstimeeKg) }} · {{ tournee.nomPressoir }}</p>
          @if (tournee.statut === 'ANNULEE') {
            <p class="mt-1 text-sm text-red-700">Motif : {{ tournee.motifAnnulation }}</p>
          } @else if (tournee.quantiteRecolteeKg > 0) {
            <p class="mt-1 text-sm text-gray-600">Récolté {{ tonnes(tournee.quantiteRecolteeKg) }}</p>
          }
        </a>
      } @empty {
        <p class="text-gray-500">{{ tournees() === null ? 'Chargement…' : periode() === 'A_VENIR' ? 'Aucune tournée à venir.' : 'Aucune tournée terminée.' }}</p>
      }
    </div>
  `,
})
export class MesTournees {
  private readonly service = inject(ChefEquipeService);
  readonly couleurs = COULEURS_STATUT_TOURNEE;
  readonly etapesActives = etapesActives;
  readonly tonnes = tonnes;
  readonly onglets: { code: Periode; libelle: string }[] = [{ code: 'A_VENIR', libelle: 'À venir' }, { code: 'TERMINEES', libelle: 'Terminées' }];
  readonly periode = signal<Periode>('A_VENIR');
  readonly tournees = toSignal(
    toObservable(this.periode).pipe(switchMap((periode) => this.service.tournees(periode).pipe(catchError(() => of([] as Tournee[] | null))))),
    { initialValue: null as Tournee[] | null },
  );
}
