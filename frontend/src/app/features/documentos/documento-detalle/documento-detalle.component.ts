import { DatePipe } from '@angular/common';
import { HttpErrorResponse, HttpResponse } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  OnInit,
  computed,
  inject,
  signal,
} from '@angular/core';
import { FormArray, FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatTabsModule } from '@angular/material/tabs';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { catchError, finalize, forkJoin, of } from 'rxjs';
import {
  ApiError,
  CategoriaResponse,
  DocumentoResponse,
  DocumentoUpdateRequest,
  DocumentoVersionResponse,
  EtiquetaResumenResponse,
  NivelConfidencialidad,
} from '../../../core/models';
import { AuthService } from '../../../core/services/auth.service';
import { CatalogoService } from '../../../core/services/catalogo.service';
import { DocumentoService } from '../../../core/services/documento.service';
import { EtiquetaService } from '../../../core/services/etiqueta.service';
import { NotificationService } from '../../../core/services/notification.service';
import {
  ConfirmDialogComponent,
  ConfirmDialogData,
  EmptyStateComponent,
  LoadingStateComponent,
  StatusBadgeComponent,
  StatusBadgeVariant,
} from '../../../shared';
import { DocumentoOcrComponent } from './components/documento-ocr/documento-ocr.component';
import { DocumentoPermisosComponent } from './components/documento-permisos/documento-permisos.component';
import { DocumentoVersionesComponent } from './components/documento-versiones/documento-versiones.component';
import { DocumentoVisorComponent } from './components/documento-visor/documento-visor.component';

export interface MetadatoVisual {
  clave: string;
  valor: string;
}

@Component({
  selector: 'app-documento-detalle',
  standalone: true,
  imports: [
    DatePipe,
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatSelectModule,
    MatTabsModule,
    LoadingStateComponent,
    EmptyStateComponent,
    StatusBadgeComponent,
    DocumentoVisorComponent,
    DocumentoVersionesComponent,
    DocumentoOcrComponent,
    DocumentoPermisosComponent,
  ],
  templateUrl: './documento-detalle.component.html',
  styleUrl: './documento-detalle.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DocumentoDetalleComponent implements OnInit {
  private readonly route = inject(ActivatedRoute);
  private readonly fb = inject(FormBuilder);
  private readonly documentoService = inject(DocumentoService);
  private readonly catalogoService = inject(CatalogoService);
  private readonly etiquetaService = inject(EtiquetaService);
  private readonly authService = inject(AuthService);
  private readonly notification = inject(NotificationService);
  private readonly dialog = inject(MatDialog);

  protected readonly loading = signal(true);
  protected readonly loadingVersions = signal(false);
  protected readonly saving = signal(false);
  protected readonly errorMessage = signal<string | null>(null);

  protected readonly documento = signal<DocumentoResponse | null>(null);
  protected readonly versiones = signal<DocumentoVersionResponse[]>([]);
  protected readonly selectedVersion = signal<DocumentoVersionResponse | null>(null);
  protected readonly categorias = signal<CategoriaResponse[]>([]);
  protected readonly etiquetas = signal<EtiquetaResumenResponse[]>([]);

  protected readonly editMode = signal(false);
  protected readonly selectedTabIndex = signal(0);
  private initialVersionId: number | null = null;

  protected readonly canManagePermissions = computed(() => {
    const doc = this.documento();
    const user = this.authService.user();
    if (!doc || !user || doc.estado === 'ELIMINADO') {
      return false;
    }

    const isResponsableSameDept =
      user.roles.includes('RESPONSABLE_AREA') &&
      doc.departamentoId === user.departamentoId &&
      (doc.nivelConfidencialidad !== 'RESTRINGIDO' || doc.registradoPorId === user.id);

    const isAdminTiAllowed =
      user.roles.includes('ADMIN_TI') &&
      (doc.nivelConfidencialidad === 'PUBLICO_INTERNO' ||
        doc.nivelConfidencialidad === 'DEPARTAMENTAL' ||
        doc.registradoPorId === user.id);

    return isResponsableSameDept || isAdminTiAllowed;
  });

  protected readonly canArchive = this.canManagePermissions;

  protected readonly canEdit = computed(() => {
    const doc = this.documento();
    const user = this.authService.user();
    if (!doc || !user || doc.estado !== 'ACTIVO') {
      return false;
    }
    if (this.canManagePermissions()) {
      return true;
    }
    return (
      doc.registradoPorId === user.id &&
      (doc.nivelConfidencialidad === 'CONFIDENCIAL' || doc.nivelConfidencialidad === 'RESTRINGIDO')
    );
  });

  protected readonly canUploadNewVersion = this.canEdit;

  protected readonly metadatosDisplay = computed<MetadatoVisual[]>(() => {
    const raw = this.documento()?.metadatosExtra;
    if (!raw) {
      return [];
    }
    try {
      const parsed = JSON.parse(raw) as unknown;
      if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
        return Object.entries(parsed as Record<string, unknown>).map(([clave, val]) => ({
          clave,
          valor: String(val ?? ''),
        }));
      }
    } catch {
      return [{ clave: 'Metadatos', valor: raw }];
    }
    return [];
  });

  protected readonly editForm = this.fb.nonNullable.group({
    nombre: ['', [Validators.required, Validators.maxLength(200)]],
    categoriaId: [0, [Validators.required]],
    fechaDocumento: ['', [Validators.required]],
    nivelConfidencialidad: ['DEPARTAMENTAL' as NivelConfidencialidad, [Validators.required]],
    numeroDocumento: ['', [Validators.maxLength(80)]],
    proveedor: ['', [Validators.maxLength(180)]],
    rucEmisor: ['', [Validators.pattern(/^$|^[0-9]{8,20}$/)]],
    descripcion: [''],
    conservarOriginalFisico: [false],
    ubicacionFisica: ['', [Validators.maxLength(200)]],
    etiquetaIds: [[] as number[]],
    metadatosPares: this.fb.array([]),
  });

  protected get metadatosArray(): FormArray {
    return this.editForm.controls.metadatosPares;
  }

  ngOnInit(): void {
    const idParam = Number(this.route.snapshot.paramMap.get('id'));
    if (!Number.isFinite(idParam) || idParam <= 0) {
      this.loading.set(false);
      this.errorMessage.set('Identificador de documento inválido.');
      return;
    }

    const tabParam = this.route.snapshot.queryParamMap?.get('tab');
    const versionParam = Number(this.route.snapshot.queryParamMap?.get('versionId'));
    this.initialVersionId =
      Number.isFinite(versionParam) && versionParam > 0 ? versionParam : null;
    if (tabParam === 'ocr') {
      this.selectedTabIndex.set(2);
    }

    this.cargarTodo(idParam);
  }

  protected recargar(): void {
    const docId = this.documento()?.id ?? Number(this.route.snapshot.paramMap.get('id'));
    if (Number.isFinite(docId) && docId > 0) {
      this.cargarTodo(docId);
    }
  }

  protected activarEdicion(): void {
    const doc = this.documento();
    if (!doc || !this.canEdit()) {
      return;
    }
    this.cargarCatalogosEdicion();
    this.poblarFormularioEdicion(doc);
    this.editMode.set(true);
    this.selectedTabIndex.set(0);
  }

  protected cancelarEdicion(): void {
    this.editMode.set(false);
  }

  protected agregarMetadato(): void {
    this.metadatosArray.push(
      this.fb.nonNullable.group({
        clave: [''],
        valor: [''],
      }),
    );
  }

  protected eliminarMetadato(index: number): void {
    this.metadatosArray.removeAt(index);
  }

  protected guardarEdicion(): void {
    const doc = this.documento();
    if (!doc || this.editForm.invalid || this.saving()) {
      this.editForm.markAllAsTouched();
      return;
    }

    const raw = this.editForm.getRawValue();
    const metadatosObj: Record<string, string> = {};
    for (const pair of raw.metadatosPares as Array<{ clave: string; valor: string }>) {
      const k = pair.clave?.trim();
      const v = pair.valor?.trim();
      if (k && v) {
        metadatosObj[k] = v;
      }
    }

    const payload: DocumentoUpdateRequest = {
      nombre: raw.nombre.trim(),
      descripcion: raw.descripcion.trim() || null,
      categoriaId: raw.categoriaId,
      fechaDocumento: raw.fechaDocumento,
      numeroDocumento: raw.numeroDocumento.trim() || null,
      proveedor: raw.proveedor.trim() || null,
      rucEmisor: raw.rucEmisor.trim() || null,
      nivelConfidencialidad: raw.nivelConfidencialidad,
      conservarOriginalFisico: raw.conservarOriginalFisico,
      ubicacionFisica: raw.conservarOriginalFisico ? raw.ubicacionFisica.trim() || null : null,
      metadatosExtra: Object.keys(metadatosObj).length > 0 ? JSON.stringify(metadatosObj) : null,
      etiquetaIds: raw.etiquetaIds,
    };

    this.saving.set(true);
    this.documentoService
      .actualizar(doc.id, payload)
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe({
        next: (updated) => {
          this.documento.set(updated);
          this.editMode.set(false);
          this.notification.success('Documento actualizado');
        },
        error: () => {
          // httpErrorInterceptor notifica errores HTTP del servidor
        },
      });
  }

  protected toggleArchivado(): void {
    const doc = this.documento();
    if (!doc || !this.canArchive()) {
      return;
    }

    const estaArchivado = doc.estado === 'ARCHIVADO';
    const dialogData: ConfirmDialogData = {
      title: estaArchivado ? 'Desarchivar documento' : 'Archivar documento',
      message: estaArchivado
        ? `¿Reactivar el documento ${doc.codigo}?`
        : `¿Archivar el documento ${doc.codigo}?`,
      confirmText: estaArchivado ? 'Desarchivar' : 'Archivar',
      cancelText: 'Cancelar',
      tone: estaArchivado ? 'primary' : 'warning',
      icon: estaArchivado ? 'unarchive' : 'archive',
    };

    this.dialog
      .open(ConfirmDialogComponent, { data: dialogData, width: '400px' })
      .afterClosed()
      .subscribe((confirmed) => {
        if (!confirmed) {
          return;
        }
        const request$ = estaArchivado
          ? this.documentoService.desarchivar(doc.id)
          : this.documentoService.archivar(doc.id);

        request$.subscribe({
          next: (updated) => {
            this.documento.set(updated);
            if (updated.estado === 'ARCHIVADO') {
              this.editMode.set(false);
            }
            this.notification.success(
              estaArchivado ? 'Documento reactivado' : 'Documento archivado',
            );
          },
        });
      });
  }

  protected descargar(version?: DocumentoVersionResponse): void {
    const doc = this.documento();
    if (!doc) {
      return;
    }
    const targetVersion = version ?? this.selectedVersion() ?? undefined;

    this.documentoService
      .obtenerArchivo(doc.id, { versionId: targetVersion?.id, preview: false })
      .subscribe({
        next: (response) => {
          this.dispararDescargaBlob(
            response,
            targetVersion?.nombreOriginal ?? `${doc.codigo}.bin`,
          );
        },
        error: (error: unknown) => {
          if (error instanceof HttpErrorResponse && error.status === 403) {
            return;
          }
          this.notification.error('No se pudo descargar el archivo');
        },
      });
  }

  protected onPreviewVersion(version: DocumentoVersionResponse): void {
    this.selectedVersion.set(version);
    this.selectedTabIndex.set(0);
  }

  protected onOpenOcrVersion(version: DocumentoVersionResponse): void {
    this.selectedVersion.set(version);
    this.selectedTabIndex.set(2);
  }

  protected onVersionUploaded(): void {
    const doc = this.documento();
    if (!doc) {
      return;
    }
    this.loadingVersions.set(true);
    forkJoin({
      documento: this.documentoService.obtenerPorId(doc.id),
      versiones: this.documentoService.listarVersiones(doc.id),
    })
      .pipe(finalize(() => this.loadingVersions.set(false)))
      .subscribe({
        next: ({ documento, versiones }) => {
          this.documento.set(documento);
          this.versiones.set(versiones);
          this.selectedVersion.set(versiones.find((v) => v.esActual) ?? versiones[0] ?? null);
        },
      });
  }

  protected confidencialidadVariant(nivel: NivelConfidencialidad): StatusBadgeVariant {
    switch (nivel) {
      case 'PUBLICO_INTERNO':
        return 'publico';
      case 'DEPARTAMENTAL':
        return 'departamental';
      case 'CONFIDENCIAL':
        return 'confidencial';
      case 'RESTRINGIDO':
        return 'restringido';
    }
  }

  private cargarTodo(docId: number): void {
    this.loading.set(true);
    this.errorMessage.set(null);

    forkJoin({
      documento: this.documentoService.obtenerPorId(docId),
      versiones: this.documentoService
        .listarVersiones(docId)
        .pipe(catchError(() => of([] as DocumentoVersionResponse[]))),
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe({
        next: ({ documento, versiones }) => {
          this.documento.set(documento);
          this.versiones.set(versiones);
          const preferred =
            (this.initialVersionId
              ? versiones.find((v) => v.id === this.initialVersionId)
              : undefined) ??
            versiones.find((v) => v.esActual) ??
            versiones[0] ??
            null;
          this.selectedVersion.set(preferred);
        },
        error: (error: unknown) => {
          this.errorMessage.set(this.resolveError(error));
        },
      });
  }

  private cargarCatalogosEdicion(): void {
    if (this.categorias().length === 0) {
      this.catalogoService
        .listarCategorias(true)
        .pipe(catchError(() => of([] as CategoriaResponse[])))
        .subscribe((cats) => this.categorias.set(cats));
    }
    if (this.etiquetas().length === 0) {
      this.etiquetaService
        .listarActivas()
        .pipe(catchError(() => of([] as EtiquetaResumenResponse[])))
        .subscribe((tags) => this.etiquetas.set(tags));
    }
  }

  private poblarFormularioEdicion(doc: DocumentoResponse): void {
    this.metadatosArray.clear();
    if (doc.metadatosExtra) {
      try {
        const parsed = JSON.parse(doc.metadatosExtra) as unknown;
        if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) {
          for (const [clave, valor] of Object.entries(parsed as Record<string, unknown>)) {
            this.metadatosArray.push(
              this.fb.nonNullable.group({
                clave: [clave],
                valor: [String(valor ?? '')],
              }),
            );
          }
        }
      } catch {
        this.metadatosArray.push(
          this.fb.nonNullable.group({
            clave: ['detalle'],
            valor: [doc.metadatosExtra],
          }),
        );
      }
    }

    this.editForm.patchValue({
      nombre: doc.nombre,
      categoriaId: doc.categoriaId,
      fechaDocumento: doc.fechaDocumento,
      nivelConfidencialidad: doc.nivelConfidencialidad,
      numeroDocumento: doc.numeroDocumento ?? '',
      proveedor: doc.proveedor ?? '',
      rucEmisor: doc.rucEmisor ?? '',
      descripcion: doc.descripcion ?? '',
      conservarOriginalFisico: doc.conservarOriginalFisico,
      ubicacionFisica: doc.ubicacionFisica ?? '',
      etiquetaIds: doc.etiquetas.map((e) => e.id),
    });
  }

  private dispararDescargaBlob(response: HttpResponse<Blob>, fallbackName: string): void {
    const blob = response.body;
    if (!blob) {
      return;
    }
    const filename = this.extractFilename(
      response.headers.get('Content-Disposition'),
      fallbackName,
    );
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = filename;
    link.click();
    URL.revokeObjectURL(url);
  }

  private extractFilename(contentDisposition: string | null, fallback: string): string {
    if (!contentDisposition) {
      return fallback;
    }
    const utf8Match = contentDisposition.match(/filename\*=UTF-8''([^;]+)/i);
    if (utf8Match?.[1]) {
      try {
        return decodeURIComponent(utf8Match[1].trim());
      } catch {
        return utf8Match[1].trim();
      }
    }
    const quotedMatch = contentDisposition.match(/filename="([^"]+)"/i);
    if (quotedMatch?.[1]) {
      return quotedMatch[1].trim();
    }
    return fallback;
  }

  private resolveError(error: unknown): string {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 403) {
        return 'Sin autorización para consultar este documento.';
      }
      if (error.status === 404) {
        return 'Documento no encontrado.';
      }
      const apiErr = error.error as Partial<ApiError> | null;
      if (apiErr?.message) {
        return apiErr.message;
      }
    }
    return 'No se pudo cargar el documento.';
  }
}
