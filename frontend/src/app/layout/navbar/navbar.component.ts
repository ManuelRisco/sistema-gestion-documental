import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDividerModule } from '@angular/material/divider';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatToolbarModule } from '@angular/material/toolbar';
import { RouterLink } from '@angular/router';
import { NavbarUserSummary } from '../navigation.config';

@Component({
  selector: 'app-navbar',
  standalone: true,
  imports: [
    MatToolbarModule,
    MatButtonModule,
    MatIconModule,
    MatMenuModule,
    MatDividerModule,
    RouterLink,
  ],
  templateUrl: './navbar.component.html',
  styleUrl: './navbar.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class NavbarComponent {
  readonly user = input<NavbarUserSummary | null>(null);
  readonly isMobile = input<boolean>(false);
  readonly sidenavOpen = input<boolean>(true);

  readonly menuToggle = output<void>();
  readonly logoutClicked = output<void>();

  protected readonly initials = computed(() => {
    const current = this.user();
    if (!current?.displayName) {
      return 'TF';
    }
    const parts = current.displayName.trim().split(/\s+/);
    if (parts.length === 1) {
      return parts[0].slice(0, 2).toUpperCase();
    }
    return `${parts[0][0] ?? ''}${parts[1][0] ?? ''}`.toUpperCase();
  });

  protected readonly roleLabel = computed(() => {
    const roles = this.user()?.roles ?? [];
    if (roles.length === 0) {
      return 'Sin rol asignado';
    }
    const labels: Record<string, string> = {
      ADMIN_TI: 'Administrador TI',
      RESPONSABLE_AREA: 'Responsable de Área',
      EMPLEADO: 'Empleado',
    };
    return roles.map((r) => labels[r] ?? r).join(', ');
  });
}
