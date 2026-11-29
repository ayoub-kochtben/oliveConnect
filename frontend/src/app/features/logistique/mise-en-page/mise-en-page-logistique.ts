import { Component, effect, inject } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { catchError, of, switchMap } from 'rxjs';

import { AuthentificationService } from '../../../core/authentification/authentification.service';
import { NotificationsService } from '../../../core/notifications/notifications.service';
import { Logo } from '../../../shared/logo/logo';
import { BandeauNotification } from '../../../shared/notifications/bandeau-notification';
import { ClocheNotifications } from '../../../shared/notifications/cloche-notifications';
import { VisiteGuidee } from '../../../shared/visite-guidee/visite-guidee';
import { LogistiqueService } from '../logistique.service';
import { ETAPES_VISITE_LOGISTIQUE, VisiteLogistique } from '../visite/visite-logistique';

/**
 * Cadre de l'espace du responsable logistique (maquettes LG1 à LG8), même cadre que l'espace collecte :
 * menu en haut sur ordinateur, menu qui défile sous la barre du haut sur téléphone.
 * La pastille d'« Accueil » compte ce qui est à traiter ; elle se met à jour à chaque notification reçue.
 */
@Component({
  selector: 'app-mise-en-page-logistique',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, Logo, ClocheNotifications, BandeauNotification, VisiteGuidee],
  templateUrl: './mise-en-page-logistique.html',
})
export class MiseEnPageLogistique {
  readonly authentification = inject(AuthentificationService);
  readonly visite = inject(VisiteLogistique);
  readonly etapesVisite = ETAPES_VISITE_LOGISTIQUE;
  private readonly router = inject(Router);
  private readonly parametres = toSignal(inject(ActivatedRoute).queryParamMap);
  private readonly service = inject(LogistiqueService);

  /** Nombre d'éléments à traiter, affiché en pastille sur « Accueil ». */
  readonly aTraiter = toSignal(
    toObservable(inject(NotificationsService).derniereRecue).pipe(
      switchMap(() => this.service.accueil().pipe(catchError(() => of(null)))),
    ),
    { initialValue: null },
  );

  readonly menu = [
    { libelle: 'Accueil', adresse: '/logistique', exact: true, visite: 'accueil', pastille: true },
    { libelle: 'Calendrier', adresse: '/logistique/calendrier', exact: false, visite: 'calendrier', pastille: false },
    { libelle: 'Ressources', adresse: '/logistique/ressources', exact: false, visite: 'ressources', pastille: false },
    { libelle: 'Approvisionnements', adresse: '/logistique/approvisionnements', exact: false, visite: 'approvisionnements', pastille: false },
    { libelle: 'Aide', adresse: '/logistique/aide', exact: false, visite: 'aide', pastille: false },
  ];

  constructor() {
    this.visite.charger();
    effect(() => {
      if (this.parametres()?.get('visite') === '1') {
        this.visite.commencer();
        this.router.navigate([], { queryParams: { visite: null }, queryParamsHandling: 'merge', replaceUrl: true });
      }
    });
  }

  nombreATraiter(): number {
    return this.aTraiter()?.aTraiter.length ?? 0;
  }

  aideDeLEcran(): { depuis: string } {
    return { depuis: this.router.url.split('?')[0] };
  }
}
