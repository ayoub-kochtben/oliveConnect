import { afterNextRender, Component, ElementRef, input, OnDestroy, viewChild } from '@angular/core';
import * as L from 'leaflet';

/** Petite carte en lecture seule qui situe un point (verger, pressoir…), avec le même fond que les autres cartes. */
@Component({
  selector: 'app-carte-point',
  template: `
    <div class="overflow-hidden rounded-xl border border-gray-200">
      <div #conteneurCarte class="h-56 w-full sm:h-64" role="img" [attr.aria-label]="'Carte : ' + libelle()"></div>
    </div>
  `,
})
export class CartePoint implements OnDestroy {
  private readonly conteneur = viewChild.required<ElementRef<HTMLDivElement>>('conteneurCarte');
  private carte?: L.Map;

  readonly latitude = input.required<number>();
  readonly longitude = input.required<number>();
  readonly libelle = input('');

  constructor() {
    afterNextRender(() => {
      const point: L.LatLngExpression = [this.latitude(), this.longitude()];
      this.carte = L.map(this.conteneur().nativeElement, { scrollWheelZoom: false }).setView(point, 15);
      L.tileLayer('https://{s}.tile.openstreetmap.fr/osmfr/{z}/{x}/{y}.png', {
        maxZoom: 19,
        attribution: '&copy; contributeurs OpenStreetMap',
      }).addTo(this.carte);
      L.circleMarker(point, { radius: 9, color: '#ffffff', weight: 3, fillColor: '#5b7a1e', fillOpacity: 1 })
        .bindTooltip(this.libelle())
        .addTo(this.carte);
    });
  }

  ngOnDestroy(): void {
    this.carte?.remove();
  }
}
