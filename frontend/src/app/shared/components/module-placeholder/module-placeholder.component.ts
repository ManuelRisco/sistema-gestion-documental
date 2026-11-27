import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { EmptyStateComponent } from '../empty-state/empty-state.component';
import { StatusBadgeComponent } from '../status-badge/status-badge.component';

@Component({
  selector: 'app-module-placeholder',
  standalone: true,
  imports: [EmptyStateComponent, StatusBadgeComponent],
  template: `
    <div class="tf-page-container">
      <div class="tf-page-header">
        <div>
          <h2 class="tf-page-title">{{ title }}</h2>
          <p class="tf-page-subtitle">{{ subtitle }}</p>
        </div>
        <app-status-badge [label]="stageLabel" variant="info" icon="construction" />
      </div>

      <app-empty-state
        [icon]="icon"
        [title]="title"
        [description]="description"
      />
    </div>
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ModulePlaceholderComponent {
  private readonly route = inject(ActivatedRoute);
  private readonly data = this.route.snapshot.data;

  protected readonly title = (this.data['title'] as string) ?? 'Módulo del sistema';
  protected readonly subtitle =
    (this.data['subtitle'] as string) ?? 'Sistema de Gestión Documental — Tecnofilm S.A.C.';
  protected readonly icon = (this.data['icon'] as string) ?? 'dashboard';
  protected readonly stageLabel = (this.data['stageLabel'] as string) ?? 'Estructura de ruta lista';
  protected readonly description =
    (this.data['description'] as string) ??
    'Ruta integrada en el layout principal. La vista funcional de este módulo se implementará en su subetapa correspondiente.';
}
