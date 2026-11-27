import { Routes } from '@angular/router';
import { authGuard } from './core/guards/auth.guard';
import { guestGuard } from './core/guards/guest.guard';
import {
  passwordChangeGuard,
  pendingPasswordChangeOnlyGuard,
} from './core/guards/password-change.guard';
import { roleGuard, uploadPermissionGuard } from './core/guards/role.guard';
import { ForceChangePasswordComponent } from './features/auth/force-change-password/force-change-password.component';
import { LoginComponent } from './features/auth/login/login.component';
import { MainLayoutComponent } from './layout/main-layout/main-layout.component';

export const routes: Routes = [
  {
    path: 'login',
    component: LoginComponent,
    canActivate: [guestGuard],
  },
  {
    path: 'auth/change-password',
    component: ForceChangePasswordComponent,
    canActivate: [authGuard, pendingPasswordChangeOnlyGuard],
  },
  {
    path: '',
    component: MainLayoutComponent,
    canActivate: [authGuard, passwordChangeGuard],
    children: [
      {
        path: '',
        pathMatch: 'full',
        redirectTo: 'dashboard',
      },
      {
        path: 'dashboard',
        loadComponent: () =>
          import('./features/dashboard/dashboard.component').then(
            (m) => m.DashboardComponent,
          ),
      },
      {
        path: 'documentos',
        loadComponent: () =>
          import('./features/documentos/documentos-list/documentos-list.component').then(
            (m) => m.DocumentosListComponent,
          ),
      },
      {
        path: 'documentos/nuevo',
        loadComponent: () =>
          import('./features/documentos/documento-registro/documento-registro.component').then(
            (m) => m.DocumentoRegistroComponent,
          ),
        canActivate: [uploadPermissionGuard],
      },
      {
        path: 'documentos/:id',
        loadComponent: () =>
          import('./features/documentos/documento-detalle/documento-detalle.component').then(
            (m) => m.DocumentoDetalleComponent,
          ),
      },
      {
        path: 'busqueda',
        loadComponent: () =>
          import('./features/busqueda/busqueda-avanzada/busqueda-avanzada.component').then(
            (m) => m.BusquedaAvanzadaComponent,
          ),
      },
      {
        path: 'ocr',
        loadComponent: () =>
          import('./features/ocr/ocr-panel/ocr-panel.component').then(
            (m) => m.OcrPanelComponent,
          ),
        canActivate: [roleGuard(['ADMIN_TI', 'RESPONSABLE_AREA'])],
      },
      {
        path: 'usuarios',
        loadComponent: () =>
          import('./features/usuarios/usuarios.component').then(
            (m) => m.UsuariosComponent,
          ),
        canActivate: [roleGuard(['ADMIN_TI'])],
      },
      {
        path: 'departamentos',
        loadComponent: () =>
          import('./features/departamentos/departamentos.component').then(
            (m) => m.DepartamentosComponent,
          ),
        canActivate: [roleGuard(['ADMIN_TI'])],
      },
      {
        path: 'categorias',
        loadComponent: () =>
          import('./features/categorias/categorias.component').then(
            (m) => m.CategoriasComponent,
          ),
        canActivate: [roleGuard(['ADMIN_TI'])],
      },
      {
        path: 'auditoria',
        loadComponent: () =>
          import('./features/auditoria/auditoria.component').then(
            (m) => m.AuditoriaComponent,
          ),
        canActivate: [roleGuard(['ADMIN_TI'])],
      },
      {
        path: 'perfil',
        loadComponent: () =>
          import('./features/perfil/perfil.component').then(
            (m) => m.PerfilComponent,
          ),
      },
    ],
  },
  {
    path: '**',
    redirectTo: 'dashboard',
  },
];
