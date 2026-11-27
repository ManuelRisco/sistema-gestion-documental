import { BreakpointObserver } from '@angular/cdk/layout';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatSidenavModule } from '@angular/material/sidenav';
import { RouterOutlet } from '@angular/router';
import { AuthService } from '../../core/services/auth.service';
import { NavbarComponent } from '../navbar/navbar.component';
import { NAV_ITEMS, NavbarUserSummary, filterNavigationItems } from '../navigation.config';
import { SidebarComponent } from '../sidebar/sidebar.component';

@Component({
  selector: 'app-main-layout',
  standalone: true,
  imports: [RouterOutlet, MatSidenavModule, SidebarComponent, NavbarComponent],
  templateUrl: './main-layout.component.html',
  styleUrl: './main-layout.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MainLayoutComponent {
  private readonly breakpointObserver = inject(BreakpointObserver);
  private readonly authService = inject(AuthService);

  protected readonly isMobile = signal(false);
  protected readonly collapsed = signal(false);
  protected readonly mobileOpen = signal(false);

  protected readonly currentUser = computed<NavbarUserSummary | null>(() => {
    const authUser = this.authService.user();
    if (!authUser) {
      return null;
    }
    return {
      displayName: this.authService.fullName(),
      username: authUser.username,
      departamentoNombre: authUser.departamentoNombre,
      roles: authUser.roles,
    };
  });

  protected readonly navItems = computed(() =>
    filterNavigationItems(
      NAV_ITEMS,
      this.authService.user() ? this.authService.roles() : [],
      this.authService.canUploadDocuments(),
    ),
  );

  protected readonly sidenavOpened = computed(() =>
    this.isMobile() ? this.mobileOpen() : true,
  );

  constructor() {
    this.breakpointObserver
      .observe(['(max-width: 960px)'])
      .pipe(takeUntilDestroyed())
      .subscribe((state) => {
        this.isMobile.set(state.matches);
        if (!state.matches) {
          this.mobileOpen.set(false);
        }
      });
  }

  protected onMenuToggle(): void {
    if (this.isMobile()) {
      this.mobileOpen.update((open) => !open);
      return;
    }
    this.collapsed.update((value) => !value);
  }

  protected onToggleDesktopCollapse(): void {
    this.collapsed.update((value) => !value);
  }

  protected onNavItemSelected(): void {
    if (this.isMobile()) {
      this.mobileOpen.set(false);
    }
  }

  protected onMobileSidenavClosed(): void {
    this.mobileOpen.set(false);
  }

  protected onLogoutRequested(): void {
    this.authService.logout().subscribe();
  }
}
