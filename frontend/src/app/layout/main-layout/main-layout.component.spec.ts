import { BreakpointObserver, BreakpointState } from '@angular/cdk/layout';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { BehaviorSubject } from 'rxjs';
import { vi } from 'vitest';
import { AuthUserResponse } from '../../core/models';
import { AuthService } from '../../core/services/auth.service';
import { routes } from '../../app.routes';
import { MainLayoutComponent } from './main-layout.component';

const USER_ADMIN: AuthUserResponse = {
  id: 1,
  username: 'admin.ti',
  email: 'admin.ti@tecnofilm.com.pe',
  nombres: 'Carlos',
  apellidos: 'Mendoza',
  departamentoId: 1,
  departamentoCodigo: 'SIS',
  departamentoNombre: 'Sistemas',
  roles: ['ADMIN_TI'],
  puedeSubirDocumentos: true,
  requiereCambioPassword: false,
  ultimoAcceso: null,
};

const USER_EMPLEADO: AuthUserResponse = {
  id: 3,
  username: 'emp.ventas',
  email: 'ventas@tecnofilm.com.pe',
  nombres: 'Lucía',
  apellidos: 'Rojas',
  departamentoId: 5,
  departamentoCodigo: 'VEN',
  departamentoNombre: 'Ventas',
  roles: ['EMPLEADO'],
  puedeSubirDocumentos: false,
  requiereCambioPassword: false,
  ultimoAcceso: null,
};

describe('MainLayoutComponent', () => {
  let breakpointSubject: BehaviorSubject<BreakpointState>;
  let router: Router;
  let authService: AuthService;
  let httpMock: HttpTestingController;

  beforeEach(async () => {
    breakpointSubject = new BehaviorSubject<BreakpointState>({
      matches: false,
      breakpoints: { '(max-width: 960px)': false },
    });

    const mainRoute = routes.find((route) => route.path === '');

    await TestBed.configureTestingModule({
      imports: [MainLayoutComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter(mainRoute?.children ?? []),
        {
          provide: BreakpointObserver,
          useValue: {
            observe: () => breakpointSubject.asObservable(),
          },
        },
      ],
    }).compileComponents();

    router = TestBed.inject(Router);
    authService = TestBed.inject(AuthService);
    httpMock = TestBed.inject(HttpTestingController);
    authService.setAuthenticatedUser(USER_ADMIN);
  });

  afterEach(() => {
    httpMock.match('/api/dashboard/resumen').forEach((req) =>
      req.flush({
        totalDocumentos: 0,
        almacenamientoBytes: 0,
        porDepartamento: [],
        porCategoria: [],
        ocr: { pendientes: 0, procesando: 0, completados: 0, errores: 0 },
        ocrTecnico: null,
        documentosRecientes: [],
      }),
    );
    httpMock.verify();
  });

  it('debería mostrar usuario, departamento, rol y las 10 opciones para ADMIN_TI', async () => {
    const fixture = TestBed.createComponent(MainLayoutComponent);
    await router.navigateByUrl('/dashboard');
    fixture.detectChanges();
    await fixture.whenStable();

    const el = fixture.nativeElement as HTMLElement;
    const navLinks = el.querySelectorAll('nav[aria-label="Navegación principal"] a.tf-nav-link');

    expect(navLinks.length).toBe(10);
    expect(el.textContent).toContain('Carlos Mendoza');
    expect(el.textContent).toContain('Sistemas');
    expect(el.textContent).toContain('Administrador TI');
  });

  it('debería actualizar dinámicamente la navegación cuando cambia el rol en AuthService', async () => {
    const fixture = TestBed.createComponent(MainLayoutComponent);
    await router.navigateByUrl('/dashboard');
    fixture.detectChanges();

    authService.setAuthenticatedUser(USER_EMPLEADO);
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    const labels = Array.from(el.querySelectorAll('.tf-nav-link__label')).map((n) =>
      n.textContent?.trim(),
    );

    expect(labels).toEqual(['Dashboard', 'Documentos', 'Búsqueda avanzada', 'Perfil']);
    expect(el.textContent).toContain('Lucía Rojas');
    expect(el.textContent).toContain('Ventas');
    expect(el.textContent).toContain('Empleado');
  });

  it('debería permitir contraer el sidebar en escritorio, adaptarse a móvil y ejecutar logout real', async () => {
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const fixture = TestBed.createComponent(MainLayoutComponent);
    await router.navigateByUrl('/dashboard');
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    const collapseBtn = el.querySelector('.tf-sidebar__collapse-btn') as HTMLButtonElement;
    collapseBtn.click();
    fixture.detectChanges();
    expect(el.querySelector('.tf-sidebar--compact')).toBeTruthy();

    breakpointSubject.next({
      matches: true,
      breakpoints: { '(max-width: 960px)': true },
    });
    fixture.detectChanges();

    const menuBtn = el.querySelector('.tf-navbar__menu-btn') as HTMLButtonElement;
    menuBtn.click();
    fixture.detectChanges();
    expect(menuBtn.getAttribute('aria-expanded')).toBe('true');

    const logoutBtn = el.querySelector('.tf-navbar__logout-btn') as HTMLButtonElement;
    logoutBtn.click();

    const logoutReq = httpMock.expectOne('/api/auth/logout');
    expect(logoutReq.request.method).toBe('POST');
    logoutReq.flush(null, { status: 204, statusText: 'No Content' });

    // Refresco silencioso CSRF tras logout
    httpMock.expectOne('/api/auth/csrf').flush({
      headerName: 'X-XSRF-TOKEN',
      parameterName: '_csrf',
      token: 'new-csrf',
    });

    expect(authService.isAuthenticated()).toBe(false);
    expect(navSpy).toHaveBeenCalledWith(['/login']);
  });
});
