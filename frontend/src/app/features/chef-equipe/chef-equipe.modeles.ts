/** Modèles de l'espace du chef d'équipe de récolte (miroirs des classes Java du même nom). */

export type StatutTournee = 'PLANIFIEE' | 'EN_COURS' | 'LIVREE' | 'CLOTUREE' | 'ANNULEE';
export type StatutRecolte = 'NON_MUR' | 'MUR' | 'EN_RECOLTE' | 'RECOLTE';
export type TypeRessource = 'TRACTEUR' | 'BENNE' | 'OUVRIER' | 'MATERIEL';
export type TypeProbleme = 'PANNE_RESSOURCE' | 'RESSOURCE_ABSENTE' | 'ACCES_IMPOSSIBLE' | 'VERGER_PAS_MUR' | 'METEO' | 'AUTRE';
export type Periode = 'AUJOURDHUI' | 'A_VENIR' | 'TERMINEES';

export interface EtapeTournee {
  ordre: number;
  demandeId: string;
  numeroDemande: string;
  vergerId: string;
  nomVerger: string;
  agriculteurId: string;
  nomAgriculteur: string;
  type: 'PLANIFIEE' | 'URGENTE';
  quantiteEstimeeKg: number;
  quantiteRecolteeKg: number | null;
  avancementPourcent: number | null;
  statutVerger: StatutRecolte | null;
  retiree: boolean | null;
  motifRetrait: string | null;
}

export interface Affectation {
  ressourceId: string;
  type: TypeRessource;
  code: string;
  nom: string;
  capaciteKg: number | null;
  nomEquipe: string | null;
}

export interface Probleme {
  identifiant: string;
  type: TypeProbleme;
  libelleType: string;
  codeRessource: string | null;
  nomVerger: string | null;
  description: string;
  date: string;
  nomAuteur: string;
  traite: boolean;
  nomTraitePar: string | null;
  reponse: string | null;
}

export interface Tournee {
  id: string;
  numero: string;
  date: string;
  statut: StatutTournee;
  libelleStatut: string;
  chefEquipeId: string;
  nomChefEquipe: string;
  pressoirId: string;
  nomPressoir: string;
  etapes: EtapeTournee[];
  affectations: Affectation[];
  quantiteEstimeeKg: number;
  quantiteRecolteeKg: number;
  avancementPourcent: number;
  capaciteBennesKg: number;
  commentaire: string | null;
  motifAnnulation: string | null;
  dateDepart: string | null;
  dateLivraison: string | null;
  commentaireDepart: string | null;
  controlesDepart: { ressourceId: string; code: string; type: TypeRessource; present: boolean; commentaire: string | null }[];
  presences: { nomEquipe: string; prevus: number; presents: number }[];
  problemes: Probleme[];
  remplacements: { ancienCode: string; nouveauCode: string; motif: string; date: string; nomAuteur: string }[];
  historique: { libelleNouveau: string; date: string; commentaire: string | null }[];
}

export interface FicheVerger {
  ordre: number;
  vergerId: string;
  code: string;
  nom: string;
  latitude: number | null;
  longitude: number | null;
  libelleDelegation: string | null;
  nomVariete: string | null;
  superficieHa: number;
  nombreArbres: number;
  niveauMaturite: number | null;
  statutRecolte: StatutRecolte;
  libelleStatutRecolte: string;
  nomAgriculteur: string;
  telephoneAgriculteur: string | null;
  numeroDemande: string;
  libelleType: string;
  quantiteEstimeeKg: number;
  commentaireDemande: string | null;
  signalements: { numero: string; libelleType: string; description: string; dateCreation: string }[];
}

export interface DepartRequete {
  controles: { ressourceId: string; present: boolean; commentaire: string | null }[];
  presences: { nomEquipe: string; presents: number }[];
  commentaire: string | null;
}

export interface SaisieRequete {
  quantiteRecolteeKg: number | null;
  avancementPourcent: number;
  statutVerger: StatutRecolte;
}

export interface ProblemeRequete {
  type: TypeProbleme;
  ressourceId: string | null;
  ordreEtape: number | null;
  description: string;
}

// --- Libellés et apparence (mêmes couleurs que l'espace collecte) ---

export const COULEURS_STATUT_TOURNEE: Record<StatutTournee, string> = {
  PLANIFIEE: 'bg-olive-100 text-olive-900',
  EN_COURS: 'bg-olive-700 text-white',
  LIVREE: 'bg-sky-100 text-sky-800',
  CLOTUREE: 'bg-gray-200 text-gray-700',
  ANNULEE: 'bg-red-100 text-red-800',
};

export const LIBELLES_ETAT_VERGER: Record<StatutRecolte, string> = {
  NON_MUR: 'Pas encore mûr',
  MUR: 'Mûr',
  EN_RECOLTE: 'En récolte',
  RECOLTE: 'Récolté',
};

export const COULEURS_ETAT_VERGER: Record<StatutRecolte, string> = {
  NON_MUR: 'bg-gray-100 text-gray-700',
  MUR: 'bg-amber-100 text-amber-800',
  EN_RECOLTE: 'bg-amber-100 text-amber-800',
  RECOLTE: 'bg-olive-100 text-olive-900',
};

export const TYPES_PROBLEME: { code: TypeProbleme; libelle: string; ressource: boolean }[] = [
  { code: 'PANNE_RESSOURCE', libelle: 'Panne d’une ressource', ressource: true },
  { code: 'RESSOURCE_ABSENTE', libelle: 'Ressource absente', ressource: true },
  { code: 'ACCES_IMPOSSIBLE', libelle: 'Accès impossible', ressource: false },
  { code: 'VERGER_PAS_MUR', libelle: 'Verger pas mûr', ressource: false },
  { code: 'METEO', libelle: 'Météo', ressource: false },
  { code: 'AUTRE', libelle: 'Autre', ressource: false },
];

export const ICONES_RESSOURCE: Record<TypeRessource, string> = { TRACTEUR: '🚜', BENNE: '🧺', OUVRIER: '👷', MATERIEL: '🪢' };

/** Étapes encore à récolter (un verger retiré ne compte plus). */
export function etapesActives(tournee: Tournee): EtapeTournee[] {
  return tournee.etapes.filter((etape) => !etape.retiree);
}

/** Libellé de l'état d'un verger dans la tournée : « À venir » tant que rien n'a été saisi. */
export function etatEtape(etape: EtapeTournee): { libelle: string; classes: string } {
  if (etape.retiree) return { libelle: 'Retiré', classes: 'bg-red-100 text-red-800' };
  if (!etape.statutVerger) return { libelle: 'À venir', classes: 'bg-gray-100 text-gray-700' };
  return { libelle: LIBELLES_ETAT_VERGER[etape.statutVerger], classes: COULEURS_ETAT_VERGER[etape.statutVerger] };
}

/** Date du jour (avec un décalage en jours) au format AAAA-MM-JJ. */
export function jour(decalage = 0): string {
  const date = new Date();
  date.setDate(date.getDate() + decalage);
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}

/** « 12,4 t » ou « 850 kg ». */
export function tonnes(kilos: number): string {
  return Math.abs(kilos) >= 1000 ? `${(kilos / 1000).toLocaleString('fr-FR', { maximumFractionDigits: 1 })} t` : `${kilos.toLocaleString('fr-FR')} kg`;
}
