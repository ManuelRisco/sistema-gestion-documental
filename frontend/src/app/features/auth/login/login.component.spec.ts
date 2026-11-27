import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { AuthUserResponse, CsrfTokenResponse } from '../../../core/models';
import { LoginComponent } from './login.component';

const CSRF_RES: CsrfTokenResponse = {
  headerName: 'X-XSRF-TOKEN',
  parameterName: '_csrf',
  token: 'csrf-login-token',
};

const USER_OK: AuthUserResponse = {
  id: 2,
  username: 'resp.contabilidad',
  email: 'resp@tecnofilm.com.pe',
  nombres: 'Ana',
  apellidos: 'Pérez',
  departamentoId: 2,
  departamentoCodigo: 'CONT',
  departamentoNombre: 'Contabilidad',
  roles: ['RESPONSABLE_AREA'],
  puedeSubirDocumentos: true,
  requiereCambioPassword: false,
  ultimoAcceso: null,
};

describe('LoginComponent', () => {
  let httpMock: HttpTestingController;
  let router: Router;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [LoginComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: {
              queryParamMap: convertToParamMap({ redirect: '/documentos' }),
            },
          },
        },
      ],
    }).compileComponents();

    httpMock = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('debería validar campos obligatorios y alternar visibilidad de contraseña', () => {
    const fixture = TestBed.createComponent(LoginComponent);
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    const submitBtn = el.querySelector('button[type="submit"]') as HTMLButtonElement;
    submitBtn.click();
    fixture.detectChanges();

    expect(fixture.componentInstance['form'].invalid).toBe(true);
    expect(el.textContent).toContain('El usuario es obligatorio');

    const pwdInput = el.querySelector('input[formControlName="password"]') as HTMLInputElement;
    const toggleBtn = el.querySelector('button[matSuffix]') as HTMLButtonElement;
    expect(pwdInput.type).toBe('password');
    toggleBtn.click();
    fixture.detectChanges();
    expect(pwdInput.type).toBe('text');
  });

  it('debería iniciar sesión exitosamente y navegar al destino autorizado', () => {
    const navSpy = vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    const fixture = TestBed.createComponent(LoginComponent);
    fixture.detectChanges();

    fixture.componentInstance['form'].setValue({
      username: 'resp.contabilidad',
      password: 'Password#2026',
    });
    fixture.componentInstance['onSubmit']();

    httpMock.expectOne('/api/auth/csrf').flush(CSRF_RES);
    httpMock.expectOne('/api/auth/login').flush(USER_OK);

    expect(navSpy).toHaveBeenCalledWith('/documentos');
  });

  it('debería redirigir a /auth/change-password si requiereCambioPassword = true', () => {
    const navSpy = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const fixture = TestBed.createComponent(LoginComponent);
    fixture.detectChanges();

    fixture.componentInstance['form'].setValue({
      username: 'resp.contabilidad',
      password: 'Password#2026',
    });
    fixture.componentInstance['onSubmit']();

    httpMock.expectOne('/api/auth/csrf').flush(CSRF_RES);
    httpMock.expectOne('/api/auth/login').flush({
      ...USER_OK,
      requiereCambioPassword: true,
    });

    expect(navSpy).toHaveBeenCalledWith(['/auth/change-password']);
  });

  it('debería mostrar error genérico en 401 sin revelar si el usuario existe y mensaje claro en 429', () => {
    const fixture = TestBed.createComponent(LoginComponent);
    fixture.detectChanges();

    fixture.componentInstance['form'].setValue({
      username: 'noexiste',
      password: '123',
    });
    fixture.componentInstance['onSubmit']();

    httpMock.expectOne('/api/auth/csrf').flush(CSRF_RES);
    httpMock
      .expectOne('/api/auth/login')
      .flush({ status: 401, message: 'Bad credentials' }, { status: 401, statusText: 'Unauthorized' });
    fixture.detectChanges();

    const alertText401 = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(alertText401).toContain('Credenciales inválidas o cuenta no disponible');
    expect(alertText401).not.toContain('noexiste');

    fixture.componentInstance['onSubmit']();
    httpMock.expectOne('/api/auth/csrf').flush(CSRF_RES);
    httpMock
      .expectOne('/api/auth/login')
      .flush(
        {
          status: 429,
          message: 'Demasiados intentos fallidos de inicio de sesión. Intente nuevamente más tarde.',
        },
        { status: 429, statusText: 'Too Many Requests' },
      );
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain(
      'Demasiados intentos fallidos',
    );
  });
});
