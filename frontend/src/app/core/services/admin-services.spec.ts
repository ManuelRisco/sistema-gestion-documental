import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { CategoriaService } from './categoria.service';
import { DepartamentoService } from './departamento.service';
import { UsuarioService } from './usuario.service';

describe('UsuarioService, DepartamentoService y CategoriaService', () => {
  let usuarioService: UsuarioService;
  let departamentoService: DepartamentoService;
  let categoriaService: CategoriaService;
  let httpMock: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    usuarioService = TestBed.inject(UsuarioService);
    departamentoService = TestBed.inject(DepartamentoService);
    categoriaService = TestBed.inject(CategoriaService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
  });

  it('UsuarioService debe listar, obtener detalle, crear, actualizar y cambiar estado', async () => {
    const listPromise = firstValueFrom(
      usuarioService.listar({ departamentoId: 2, page: 0, size: 10, sort: 'username,asc' }),
    );
    const listReq = httpMock.expectOne((r) => r.url === '/api/usuarios');
    expect(listReq.request.params.get('departamentoId')).toBe('2');
    expect(listReq.request.params.get('size')).toBe('10');
    listReq.flush({
      content: [],
      page: 0,
      size: 10,
      totalElements: 0,
      totalPages: 0,
      first: true,
      last: true,
    });
    expect((await listPromise).totalElements).toBe(0);

    const getPromise = firstValueFrom(usuarioService.obtenerPorId(5));
    httpMock.expectOne('/api/usuarios/5').flush({ id: 5, username: 'usuario.demo' });
    expect((await getPromise).username).toBe('usuario.demo');

    const createPromise = firstValueFrom(
      usuarioService.crear({
        username: 'ana.vega',
        email: 'ana@tecnofilm.com.pe',
        password: 'ClaveFuerte#2026',
        nombres: 'Ana',
        apellidos: 'Vega',
        departamentoId: 2,
        roles: ['EMPLEADO'],
        puedeSubirDocumentos: true,
      }),
    );
    const createReq = httpMock.expectOne('/api/usuarios');
    expect(createReq.request.method).toBe('POST');
    createReq.flush({ id: 8, username: 'ana.vega' });
    expect((await createPromise).id).toBe(8);

    const updatePromise = firstValueFrom(
      usuarioService.actualizar(8, {
        email: 'ana.vega@tecnofilm.com.pe',
        nombres: 'Ana María',
        apellidos: 'Vega',
        departamentoId: 2,
        roles: ['RESPONSABLE_AREA'],
        puedeSubirDocumentos: true,
      }),
    );
    const updateReq = httpMock.expectOne('/api/usuarios/8');
    expect(updateReq.request.method).toBe('PUT');
    updateReq.flush({ id: 8, nombres: 'Ana María' });
    expect((await updatePromise).nombres).toBe('Ana María');

    const statePromise = firstValueFrom(usuarioService.cambiarEstado(8, false));
    const stateReq = httpMock.expectOne('/api/usuarios/8/estado');
    expect(stateReq.request.method).toBe('PATCH');
    expect(stateReq.request.body).toEqual({ activo: false });
    stateReq.flush({ id: 8, activo: false });
    expect((await statePromise).activo).toBe(false);
  });

  it('DepartamentoService debe consumir todos los endpoints de departamentos', async () => {
    const listPromise = firstValueFrom(departamentoService.listar(false));
    httpMock.expectOne('/api/departamentos?soloActivos=false').flush([]);
    expect(await listPromise).toEqual([]);

    const createPromise = firstValueFrom(
      departamentoService.crear({ codigo: 'LOG', nombre: 'Logística', descripcion: null }),
    );
    const postReq = httpMock.expectOne('/api/departamentos');
    expect(postReq.request.method).toBe('POST');
    postReq.flush({ id: 9, codigo: 'LOG' });
    expect((await createPromise).id).toBe(9);

    const updPromise = firstValueFrom(
      departamentoService.actualizar(9, { codigo: 'LOG', nombre: 'Logística Central' }),
    );
    const putReq = httpMock.expectOne('/api/departamentos/9');
    expect(putReq.request.method).toBe('PUT');
    putReq.flush({ id: 9, nombre: 'Logística Central' });
    expect((await updPromise).nombre).toBe('Logística Central');

    const patchPromise = firstValueFrom(departamentoService.cambiarEstado(9, false));
    const patchReq = httpMock.expectOne('/api/departamentos/9/estado');
    expect(patchReq.request.method).toBe('PATCH');
    expect(patchReq.request.body).toEqual({ activo: false });
    patchReq.flush({ id: 9, activo: false });
    expect((await patchPromise).activo).toBe(false);
  });

  it('CategoriaService debe consumir todos los endpoints de categorías', async () => {
    const listPromise = firstValueFrom(categoriaService.listar(false));
    httpMock.expectOne('/api/categorias?soloActivas=false').flush([]);
    expect(await listPromise).toEqual([]);

    const createPromise = firstValueFrom(
      categoriaService.crear({
        codigo: 'CERT',
        nombre: 'Certificados',
        descripcion: 'Calidad',
        requiereOcrPorDefecto: true,
      }),
    );
    const postReq = httpMock.expectOne('/api/categorias');
    expect(postReq.request.method).toBe('POST');
    postReq.flush({ id: 12, codigo: 'CERT' });
    expect((await createPromise).id).toBe(12);

    const updPromise = firstValueFrom(
      categoriaService.actualizar(12, {
        codigo: 'CERT',
        nombre: 'Certificados ISO',
        requiereOcrPorDefecto: false,
      }),
    );
    const putReq = httpMock.expectOne('/api/categorias/12');
    expect(putReq.request.method).toBe('PUT');
    putReq.flush({ id: 12, nombre: 'Certificados ISO' });
    expect((await updPromise).nombre).toBe('Certificados ISO');

    const patchPromise = firstValueFrom(categoriaService.cambiarEstado(12, false));
    const patchReq = httpMock.expectOne('/api/categorias/12/estado');
    expect(patchReq.request.method).toBe('PATCH');
    expect(patchReq.request.body).toEqual({ activo: false });
    patchReq.flush({ id: 12, activo: false });
    expect((await patchPromise).activo).toBe(false);
  });
});
