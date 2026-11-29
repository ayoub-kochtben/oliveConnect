import { Routes } from '@angular/router';

import { connecteGuard, dejaConnecteGuard, roleGuard } from './core/authentification/role.guard';
import { ConnexionAdministration } from './features/administration/connexion-administration/connexion-administration';
import { PageErreur } from './features/erreurs/page-erreur';
import { Accueil } from './features/public/accueil/accueil';
import { Connexion } from './features/public/connexion/connexion';
import { Inscription } from './features/public/inscription/inscription';
import { InscriptionEnvoyee } from './features/public/inscription/inscription-envoyee';

/** Adresses de l'application. Chaque espace n'est accessible qu'au rôle indiqué. */
export const routes: Routes = [
  // Pages publiques
  { path: '', component: Accueil, title: 'OliveConnect' },
  { path: 'connexion', component: Connexion, canActivate: [dejaConnecteGuard], title: 'Connexion · OliveConnect' },
  { path: 'inscription', component: Inscription, canActivate: [dejaConnecteGuard], title: 'Inscription · OliveConnect' },
  { path: 'inscription/envoyee', component: InscriptionEnvoyee, title: 'Demande envoyée · OliveConnect' },
  {
    path: 'carte',
    title: 'Carte des vergers · OliveConnect',
    loadComponent: () => import('./features/public/carte-publique/carte-publique').then((m) => m.CartePublique),
  },
  {
    path: 'mot-de-passe-oublie',
    title: 'Mot de passe oublié · OliveConnect',
    canActivate: [dejaConnecteGuard],
    loadComponent: () => import('./features/public/mot-de-passe-oublie/mot-de-passe-oublie').then((m) => m.MotDePasseOublie),
  },
  {
    path: 'administration/connexion',
    component: ConnexionAdministration,
    canActivate: [dejaConnecteGuard],
    title: 'Espace administrateur · OliveConnect',
  },

  // Espace de l'administrateur : menu commun et ses pages.
  // Chargées seulement quand un administrateur les ouvre : les autres visiteurs ne téléchargent pas ce code.
  {
    path: 'administration',
    loadComponent: () =>
      import('./features/administration/mise-en-page/mise-en-page-administration').then((m) => m.MiseEnPageAdministration),
    canActivate: [roleGuard('ADMINISTRATEUR')],
    children: [
      {
        path: '',
        title: 'Administration · OliveConnect',
        loadComponent: () =>
          import('./features/administration/accueil/accueil-administration').then((m) => m.AccueilAdministration),
      },
      {
        path: 'inscriptions',
        title: 'Inscriptions · Administration',
        loadComponent: () =>
          import('./features/administration/inscriptions/inscriptions-administration').then((m) => m.InscriptionsAdministration),
      },
      {
        path: 'utilisateurs',
        title: 'Utilisateurs · Administration',
        loadComponent: () =>
          import('./features/administration/utilisateurs/utilisateurs-administration').then((m) => m.UtilisateursAdministration),
      },
      {
        path: 'ressources',
        title: 'Ressources · Administration',
        loadComponent: () =>
          import('./features/administration/ressources/ressources-administration').then((m) => m.RessourcesAdministration),
      },
      {
        path: 'carte',
        title: 'Carte · Administration',
        loadComponent: () => import('./features/administration/carte/carte-administration').then((m) => m.CarteAdministration),
      },
      {
        path: 'referentiels',
        title: 'Référentiels · Administration',
        loadComponent: () =>
          import('./features/administration/referentiels/referentiels-administration').then((m) => m.ReferentielsAdministration),
      },
      {
        path: 'imports',
        title: 'Imports · Administration',
        loadComponent: () => import('./features/administration/imports/imports-administration').then((m) => m.ImportsAdministration),
      },
      {
        path: 'imports/sources',
        title: 'Sources des imports · Administration',
        loadComponent: () => import('./features/administration/imports/sources-imports').then((m) => m.SourcesImports),
      },
      {
        path: 'parametres',
        title: 'Paramètres · Administration',
        loadComponent: () =>
          import('./features/administration/parametres/parametres-administration').then((m) => m.ParametresAdministration),
      },
      {
        path: 'supervision',
        title: 'Supervision · Administration',
        loadComponent: () =>
          import('./features/administration/supervision/supervision-administration').then((m) => m.SupervisionAdministration),
      },
      { path: 'notifications', title: 'Notifications · Administration', loadComponent: () => import('./features/compte/notifications/page-notifications').then((m) => m.PageNotifications), },
      { path: 'profil', title: 'Mon profil · Administration', loadComponent: () => import('./features/compte/profil/page-profil').then((m) => m.PageProfil), },
    ],
  },

  // Espace de l'agriculteur : menu commun (barre d'onglets sur téléphone) et ses pages, chargées à la demande
  {
    path: 'agriculteur',
    loadComponent: () =>
      import('./features/agriculteur/mise-en-page/mise-en-page-agriculteur').then((m) => m.MiseEnPageAgriculteur),
    canActivate: [roleGuard('AGRICULTEUR')],
    children: [
      {
        path: '',
        title: 'Mon espace · OliveConnect',
        loadComponent: () => import('./features/agriculteur/accueil/accueil-agriculteur').then((m) => m.AccueilAgriculteur),
      },
      {
        path: 'vergers',
        title: 'Mes vergers · OliveConnect',
        loadComponent: () => import('./features/agriculteur/vergers/vergers-agriculteur').then((m) => m.VergersAgriculteur),
      },
      {
        path: 'demandes',
        title: 'Mes demandes · OliveConnect',
        loadComponent: () => import('./features/agriculteur/demandes/demandes-agriculteur').then((m) => m.DemandesAgriculteur),
      },
      {
        path: 'demandes/nouvelle',
        title: 'Déclarer une récolte · OliveConnect',
        loadComponent: () => import('./features/agriculteur/demandes/declarer-recolte').then((m) => m.DeclarerRecolte),
      },
      {
        path: 'signalements',
        title: 'Mes signalements · OliveConnect',
        loadComponent: () =>
          import('./features/agriculteur/signalements/signalements-agriculteur').then((m) => m.SignalementsAgriculteur),
      },
      { path: 'compte', title: 'Mon profil · OliveConnect', loadComponent: () => import('./features/compte/profil/page-profil').then((m) => m.PageProfil), },
      { path: 'notifications', title: 'Notifications · OliveConnect', loadComponent: () => import('./features/compte/notifications/page-notifications').then((m) => m.PageNotifications), },
      {
        path: 'aide',
        title: 'Aide · OliveConnect',
        loadComponent: () => import('./features/agriculteur/aide/aide-agriculteur').then((m) => m.AideAgriculteur),
      },
    ],
  },

  // Espace du responsable de collecte : demandes, planification, tournées, alertes, carte ; pages chargées à la demande
  {
    path: 'collecte',
    loadComponent: () => import('./features/collecte/mise-en-page/mise-en-page-collecte').then((m) => m.MiseEnPageCollecte),
    canActivate: [roleGuard('RESPONSABLE_COLLECTE')],
    children: [
      { path: '', title: 'Collecte · OliveConnect', loadComponent: () => import('./features/collecte/accueil/accueil-collecte').then((m) => m.AccueilCollecte) },
      { path: 'demandes', title: 'Demandes · Collecte', loadComponent: () => import('./features/collecte/demandes/demandes-collecte').then((m) => m.DemandesCollecte) },
      { path: 'planifier', title: 'Planifier une tournée · Collecte', loadComponent: () => import('./features/collecte/planifier/planifier-tournee').then((m) => m.PlanifierTournee) },
      { path: 'tournees', title: 'Tournées · Collecte', loadComponent: () => import('./features/collecte/tournees/tournees-collecte').then((m) => m.TourneesCollecte) },
      { path: 'alertes', title: 'Alertes · Collecte', loadComponent: () => import('./features/collecte/alertes/alertes-collecte').then((m) => m.AlertesCollecte) },
      { path: 'carte', title: 'Carte · Collecte', loadComponent: () => import('./features/collecte/carte/carte-collecte').then((m) => m.CarteCollecte) },
      { path: 'aide', title: 'Aide · Collecte', loadComponent: () => import('./features/collecte/aide/aide-collecte').then((m) => m.AideCollecte) },
      { path: 'notifications', title: 'Notifications · Collecte', loadComponent: () => import('./features/compte/notifications/page-notifications').then((m) => m.PageNotifications) },
      { path: 'profil', title: 'Mon profil · Collecte', loadComponent: () => import('./features/compte/profil/page-profil').then((m) => m.PageProfil) },
    ],
  },

  // Espace du responsable du pressoir : réception des bennes, historique, capacité, tableau de bord ; pages chargées à la demande
  {
    path: 'pressoir',
    loadComponent: () => import('./features/pressoir/mise-en-page/mise-en-page-pressoir').then((m) => m.MiseEnPagePressoir),
    canActivate: [roleGuard('RESPONSABLE_PRESSOIR')],
    children: [
      { path: '', title: 'Réception · Pressoir', loadComponent: () => import('./features/pressoir/reception/reception-pressoir').then((m) => m.ReceptionPressoir) },
      { path: 'historique', title: 'Historique · Pressoir', loadComponent: () => import('./features/pressoir/historique/historique-pressoir').then((m) => m.HistoriquePressoir) },
      { path: 'capacite', title: 'Capacité · Pressoir', loadComponent: () => import('./features/pressoir/capacite/capacite-pressoir').then((m) => m.CapacitePressoir) },
      { path: 'tableau-de-bord', title: 'Tableau de bord · Pressoir', loadComponent: () => import('./features/pressoir/tableau-de-bord/tableau-de-bord-pressoir').then((m) => m.TableauDeBordPressoir) },
      { path: 'aide', title: 'Aide · Pressoir', loadComponent: () => import('./features/pressoir/aide/aide-pressoir').then((m) => m.AidePressoir) },
      { path: 'notifications', title: 'Notifications · Pressoir', loadComponent: () => import('./features/compte/notifications/page-notifications').then((m) => m.PageNotifications) },
      { path: 'profil', title: 'Mon profil · Pressoir', loadComponent: () => import('./features/compte/profil/page-profil').then((m) => m.PageProfil) },
    ],
  },

  // Changement obligatoire d'un mot de passe provisoire (tous les rôles)
  {
    path: 'mot-de-passe',
    title: 'Choisir mon mot de passe · OliveConnect',
    canActivate: [connecteGuard],
    loadComponent: () => import('./features/compte/changement-mot-de-passe').then((m) => m.ChangementMotDePasse),
  },

  // Espace du chef d'équipe : tournée du jour, départ, saisie sur le terrain, livraison ; pages chargées à la demande
  {
    path: 'chef-equipe',
    loadComponent: () => import('./features/chef-equipe/mise-en-page/mise-en-page-chef-equipe').then((m) => m.MiseEnPageChefEquipe),
    canActivate: [roleGuard('CHEF_EQUIPE')],
    children: [
      { path: '', title: 'Aujourd’hui · Chef d’équipe', loadComponent: () => import('./features/chef-equipe/aujourdhui/aujourdhui-chef-equipe').then((m) => m.AujourdhuiChefEquipe) },
      { path: 'tournees', title: 'Mes tournées · Chef d’équipe', loadComponent: () => import('./features/chef-equipe/tournees/mes-tournees').then((m) => m.MesTournees) },
      { path: 'tournees/:id', title: 'Tournée · Chef d’équipe', loadComponent: () => import('./features/chef-equipe/tournee/tournee-chef-equipe').then((m) => m.TourneeChefEquipe) },
      { path: 'tournees/:id/depart', title: 'Démarrer la tournée · Chef d’équipe', loadComponent: () => import('./features/chef-equipe/depart/verification-depart').then((m) => m.VerificationDepart) },
      { path: 'tournees/:id/livraison', title: 'Livrer au pressoir · Chef d’équipe', loadComponent: () => import('./features/chef-equipe/livraison/livraison-pressoir').then((m) => m.LivraisonPressoir) },
      { path: 'tournees/:id/vergers/:ordre', title: 'Verger · Chef d’équipe', loadComponent: () => import('./features/chef-equipe/verger/fiche-verger-tournee').then((m) => m.FicheVergerTournee) },
      { path: 'signaler', title: 'Signaler un problème · Chef d’équipe', loadComponent: () => import('./features/chef-equipe/probleme/signaler-probleme').then((m) => m.SignalerProbleme) },
      { path: 'aide', title: 'Aide · Chef d’équipe', loadComponent: () => import('./features/chef-equipe/aide/aide-chef-equipe').then((m) => m.AideChefEquipe) },
      { path: 'notifications', title: 'Notifications · Chef d’équipe', loadComponent: () => import('./features/compte/notifications/page-notifications').then((m) => m.PageNotifications) },
      { path: 'profil', title: 'Mon profil · Chef d’équipe', loadComponent: () => import('./features/compte/profil/page-profil').then((m) => m.PageProfil) },
    ],
  },
  // Espace du responsable logistique : à traiter, calendrier, ressources et équipes, approvisionnements ; pages chargées à la demande
  {
    path: 'logistique',
    loadComponent: () => import('./features/logistique/mise-en-page/mise-en-page-logistique').then((m) => m.MiseEnPageLogistique),
    canActivate: [roleGuard('RESPONSABLE_LOGISTIQUE')],
    children: [
      { path: '', title: 'Logistique · OliveConnect', loadComponent: () => import('./features/logistique/accueil/accueil-logistique').then((m) => m.PageAccueilLogistique) },
      { path: 'calendrier', title: 'Calendrier · Logistique', loadComponent: () => import('./features/logistique/calendrier/calendrier-ressources').then((m) => m.CalendrierRessources) },
      // Même page que l'administration : ressources et équipes d'ouvriers (adresses /api/ressources et /api/equipes ouvertes à ce rôle)
      { path: 'ressources', title: 'Ressources · Logistique', loadComponent: () => import('./features/administration/ressources/ressources-administration').then((m) => m.RessourcesAdministration) },
      { path: 'approvisionnements', title: 'Approvisionnements · Logistique', loadComponent: () => import('./features/logistique/approvisionnements/approvisionnements-logistique').then((m) => m.ApprovisionnementsLogistique) },
      { path: 'aide', title: 'Aide · Logistique', loadComponent: () => import('./features/logistique/aide/aide-logistique').then((m) => m.AideLogistique) },
      { path: 'notifications', title: 'Notifications · Logistique', loadComponent: () => import('./features/compte/notifications/page-notifications').then((m) => m.PageNotifications) },
      { path: 'profil', title: 'Mon profil · Logistique', loadComponent: () => import('./features/compte/profil/page-profil').then((m) => m.PageProfil) },
    ],
  },

  // Pages d'erreur : page réservée à un autre profil, adresse inconnue
  { path: 'acces-refuse', component: PageErreur, data: { type: 'acces-refuse' }, title: 'Accès refusé · OliveConnect' },
  { path: '**', component: PageErreur, data: { type: 'introuvable' }, title: 'Page introuvable · OliveConnect' },
];
