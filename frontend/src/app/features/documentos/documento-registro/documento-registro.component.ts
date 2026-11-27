import { HttpErrorResponse, HttpEventType } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  OnInit,
  computed,
  inject,
  signal,
} from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { AbstractControl, FormArray, FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatExpansionModule } from '@angular/material/expansion';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatSelectModule } from '@angular/material/select';
import { Router, RouterLink } from '@angular/router';
import { Subscription, catchError, finalize, of, startWith } from 'rxjs';
import { environment } from '../../../../environments/environment';
import {
  ApiError,
  CategoriaResponse,
  DepartamentoResponse,
  DocumentoCreateRequest,
  DocumentoMetadataSugeridaResponse,
  DocumentoPermisoRequest,
  DuplicateFileWarningResponse,
  EtiquetaResumenResponse,
  NivelConfidencialidad,
  OrigenRegistro,
} from '../../../core/models';
import { AuthService } from '../../../core/services/auth.service';
import { CatalogoService } from '../../../core/services/catalogo.service';
import { DocumentoService } from '../../../core/services/documento.service';
import { EtiquetaService } from '../../../core/services/etiqueta.service';
import { NotificationService } from '../../../core/services/notification.service';
import { ConfirmDialogComponent, ConfirmDialogData, FileSizePipe } from '../../../shared';
import { DocumentoPermisosComponent } from '../documento-detalle/components/documento-permisos/documento-permisos.component';

const COMMERCIAL_CATEGORIES = new Set(['FACT', 'ORDC', 'CONT']);
const NUMBERED_CATEGORIES = new Set(['FACT', 'ORDC', 'CONT', 'MEMO', 'ACTA', 'PLAN', 'POLP', 'INFT']);
const ANALYZABLE_EXTENSIONS = new Set(['pdf', 'jpg', 'jpeg', 'png', 'tiff', 'tif']);
const MAX_UPLOAD_BYTES = environment.maxUploadSizeMb * 1024 * 1024;
const ALLOWED_EXTENSIONS = new Set<string>(environment.allowedExtensions);

const TRACKED_SUGGESTION_FIELDS = [
  'nombre',
  'categoriaId',
  'fechaDocumento',
  'numeroDocumento',
  'proveedor',
  'rucEmisor',
] as const;

type TrackedField = (typeof TRACKED_SUGGESTION_FIELDS)[number];

const FIELD_LABELS: Record<string, string> = {
  tipoDocumentoDetectado: 'Tipo de comprobante',
  rucEmisor: 'RUC emisor',
  razonSocialEmisor: 'Razón social emisor',
  serie: 'Serie',
  correlativo: 'Correlativo',
  fechaEmision: 'Fecha de emisión',
  moneda: 'Moneda',
  baseImponible: 'Base imponible',
  igv: 'IGV',
  importeTotal: 'Importe total',
  clienteNumeroDocumento: 'Documento cliente',
  clienteNombre: 'Cliente',
};

const DOC_TYPE_LABELS: Record<string, string> = {
  FACTURA_ELECTRONICA: 'Factura electrónica',
  FACTURA: 'Factura',
  BOLETA_VENTA: 'Boleta de venta',
  NOTA_CREDITO: 'Nota de crédito',
  NOTA_DEBITO: 'Nota de débito',
  RECIBO_HONORARIOS: 'Recibo por honorarios',
  GUIA_REMISION: 'Guía de remisión',
  ORDEN_COMPRA: 'Orden de compra',
};

@Component({
  selector: 'app-documento-registro',
  standalone: true,
  imports: [
    ReactiveFormsModule,
    RouterLink,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatExpansionModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatProgressBarModule,
    MatSelectModule,
    FileSizePipe,
    DocumentoPermisosComponent,
  ],
  templateUrl: './documento-registro.component.html',
  styleUrl: './documento-registro.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DocumentoRegistroComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly destroyRef = inject(DestroyRef);
  private readonly documentoService = inject(DocumentoService);
  private readonly catalogoService = inject(CatalogoService);
  private readonly etiquetaService = inject(EtiquetaService);
  private readonly authService = inject(AuthService);
  private readonly notification = inject(NotificationService);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);

  private activeUploadSub: Subscription | null = null;
  private activeAnalysisSub: Subscription | null = null;
  private applyingSuggestions = false;
  private readonly userEditedFields = new Set<string>();
  private readonly userEditedMetaKeys = new Set<string>();
  private readonly suggestedMetaKeys = new Set<string>();

  protected readonly categorias = signal<CategoriaResponse[]>([]);
  protected readonly departamentos = signal<DepartamentoResponse[]>([]);
  protected readonly etiquetas = signal<EtiquetaResumenResponse[]>([]);

  protected readonly selectedFile = signal<File | null>(null);
  protected readonly fileError = signal<string | null>(null);
  protected readonly isDragOver = signal(false);

  protected readonly analyzing = signal(false);
  protected readonly analysisId = signal<string | null>(null);
  protected readonly analysisResult = signal<DocumentoMetadataSugeridaResponse | null>(null);
  protected readonly analysisError = signal<string | null>(null);
  protected readonly suggestedFields = signal<ReadonlySet<string>>(new Set());
  protected readonly extraPanelExpanded = signal(false);

  protected readonly uploading = signal(false);
  protected readonly uploadProgress = signal(0);
  protected readonly submitError = signal<string | null>(null);

  protected readonly acceptAttribute = environment.allowedExtensions
    .map((ext) => `.${ext}`)
    .join(',');

  protected readonly isAdminTi = computed(() => this.authService.hasAnyRole(['ADMIN_TI']));
  protected readonly canManagePermissions = computed(() =>
    this.authService.hasAnyRole(['ADMIN_TI', 'RESPONSABLE_AREA']),
  );
  protected readonly userDepartment = this.authService.department;
  protected readonly permisosIniciales = signal<DocumentoPermisoRequest[]>([]);

  protected readonly unrecognizedFieldLabels = computed(() => {
    const res = this.analysisResult();
    if (!res) {
      return [];
    }
    return res.camposNoReconocidos.map((key) => FIELD_LABELS[key] ?? key);
  });

  protected readonly form = this.fb.nonNullable.group({
    nombre: ['', [Validators.required, Validators.maxLength(200)]],
    categoriaId: [null as number | null, [Validators.required]],
    departamentoId: [this.authService.department()?.id ?? (null as number | null), [Validators.required]],
    fechaDocumento: [this.todayIsoDate(), [Validators.required]],
    nivelConfidencialidad: ['DEPARTAMENTAL' as NivelConfidencialidad, [Validators.required]],
    numeroDocumento: ['', [Validators.maxLength(80)]],
    proveedor: ['', [Validators.maxLength(180)]],
    rucEmisor: ['', [Validators.pattern(/^$|^[0-9]{8,20}$/)]],
    etiquetaIds: [[] as number[]],
    descripcion: [''],
    origenRegistro: ['NUEVO_DOCUMENTO' as OrigenRegistro],
    conservarOriginalFisico: [false],
    ubicacionFisica: ['', [Validators.maxLength(200)]],
    metadatosPares: this.fb.array([]),
  });

  private readonly categoriaIdSignal = toSignal(
    this.form.controls.categoriaId.valueChanges.pipe(startWith(this.form.controls.categoriaId.value)),
    { initialValue: this.form.controls.categoriaId.value },
  );

  private readonly conservarOriginalSignal = toSignal(
    this.form.controls.conservarOriginalFisico.valueChanges.pipe(
      startWith(this.form.controls.conservarOriginalFisico.value),
    ),
    { initialValue: this.form.controls.conservarOriginalFisico.value },
  );

  protected readonly selectedCategoryCode = computed(() => {
    const id = this.categoriaIdSignal();
    return this.categorias().find((cat) => cat.id === id)?.codigo ?? null;
  });

  protected readonly showCommercialFields = computed(() => {
    const code = this.selectedCategoryCode();
    return code !== null && COMMERCIAL_CATEGORIES.has(code);
  });

  protected readonly showNumberField = computed(() => {
    const code = this.selectedCategoryCode();
    return code === null || NUMBERED_CATEGORIES.has(code);
  });

  protected readonly showUbicacionFisica = computed(() => this.conservarOriginalSignal() === true);

  protected get metadatosArray(): FormArray {
    return this.form.controls.metadatosPares;
  }

  constructor() {
    this.destroyRef.onDestroy(() => {
      this.activeUploadSub?.unsubscribe();
      this.activeAnalysisSub?.unsubscribe();
    });
  }

  ngOnInit(): void {
    const deptId = this.authService.department()?.id ?? null;
    if (deptId && !this.form.controls.departamentoId.value) {
      this.form.controls.departamentoId.setValue(deptId);
    }

    const trackedControls: ReadonlyArray<readonly [TrackedField, AbstractControl<unknown>]> = [
      ['nombre', this.form.controls.nombre],
      ['categoriaId', this.form.controls.categoriaId],
      ['fechaDocumento', this.form.controls.fechaDocumento],
      ['numeroDocumento', this.form.controls.numeroDocumento],
      ['proveedor', this.form.controls.proveedor],
      ['rucEmisor', this.form.controls.rucEmisor],
    ];

    for (const [field, control] of trackedControls) {
      control.valueChanges
        .pipe(takeUntilDestroyed(this.destroyRef))
        .subscribe(() => {
          if (this.applyingSuggestions) {
            return;
          }
          this.userEditedFields.add(field);
          this.clearFieldSuggestion(field);
        });
    }

    this.catalogoService
      .listarCategorias(true)
      .pipe(catchError(() => of([] as CategoriaResponse[])))
      .subscribe((cats) => {
        this.categorias.set(cats);
        const currentAnalysis = this.analysisResult();
        if (currentAnalysis) {
          this.applyWithGuard(() => {
            const next = new Set(this.suggestedFields());
            if (this.applyCategorySuggestion(currentAnalysis.categoriaSugeridaCodigo)) {
              next.add('categoriaId');
              this.suggestedFields.set(next);
            }
          });
        }
      });

    if (this.isAdminTi()) {
      this.catalogoService
        .listarDepartamentos(true)
        .pipe(catchError(() => of([] as DepartamentoResponse[])))
        .subscribe((deps) => this.departamentos.set(deps));
    }

    this.etiquetaService
      .listarActivas()
      .pipe(catchError(() => of([] as EtiquetaResumenResponse[])))
      .subscribe((tags) => this.etiquetas.set(tags));
  }

  protected isSuggested(field: TrackedField): boolean {
    return this.suggestedFields().has(field);
  }

  protected onFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0] ?? null;
    if (file) {
      this.asignarArchivo(file);
    }
    input.value = '';
  }

  protected onDragOver(event: DragEvent): void {
    event.preventDefault();
    event.stopPropagation();
    this.isDragOver.set(true);
  }

  protected onDragLeave(event: DragEvent): void {
    event.preventDefault();
    event.stopPropagation();
    this.isDragOver.set(false);
  }

  protected onDrop(event: DragEvent): void {
    event.preventDefault();
    event.stopPropagation();
    this.isDragOver.set(false);

    const file = event.dataTransfer?.files?.[0] ?? null;
    if (file) {
      this.asignarArchivo(file);
    }
  }

  protected quitarArchivo(): void {
    if (this.uploading()) {
      return;
    }
    this.resetAnalysisState();
    this.selectedFile.set(null);
    this.fileError.set(null);
    this.uploadProgress.set(0);
  }

  protected reanalizarArchivo(): void {
    const file = this.selectedFile();
    if (file && !this.analyzing() && !this.uploading()) {
      const ext = this.extractExtension(file.name);
      if (ANALYZABLE_EXTENSIONS.has(ext)) {
        this.iniciarAnalisis(file);
      }
    }
  }

  protected agregarMetadato(): void {
    this.appendMetadataRow('', '', false);
  }

  protected eliminarMetadato(index: number): void {
    const row = this.metadatosArray.at(index);
    const key = String(row?.get('clave')?.value ?? '').trim().toLowerCase();
    if (key) {
      this.userEditedMetaKeys.add(key);
      this.suggestedMetaKeys.delete(key);
    }
    this.metadatosArray.removeAt(index);
  }

  protected onPermisosDraftChange(permisos: DocumentoPermisoRequest[]): void {
    this.permisosIniciales.set(permisos);
  }

  protected cancelarSubida(): void {
    if (!this.uploading()) {
      return;
    }
    this.activeUploadSub?.unsubscribe();
    this.activeUploadSub = null;
    this.uploading.set(false);
    this.uploadProgress.set(0);
    this.notification.warning('Subida cancelada');
  }

  protected onSubmit(): void {
    if (this.uploading()) {
      return;
    }

    const file = this.selectedFile();
    if (!file) {
      this.fileError.set('Selecciona un archivo.');
    }

    if (this.form.invalid || !file) {
      this.form.markAllAsTouched();
      return;
    }

    const details = [this.form.controls.nombre.value.trim(), file.name];
    const permisosCount = this.canManagePermissions() ? this.permisosIniciales().length : 0;
    if (permisosCount > 0) {
      details.push(`Permisos: ${permisosCount}`);
    }

    const dialogData: ConfirmDialogData = {
      title: 'Confirmar registro',
      message: '¿Guardar el documento y su archivo en el repositorio?',
      details,
      confirmText: 'Guardar',
      cancelText: 'Cancelar',
      tone: 'primary',
      icon: 'upload_file',
    };

    this.dialog
      .open(ConfirmDialogComponent, { data: dialogData, width: '420px' })
      .afterClosed()
      .subscribe((confirmed) => {
        if (confirmed) {
          this.enviarRegistro(false);
        }
      });
  }

  private asignarArchivo(file: File): void {
    const extension = this.extractExtension(file.name);
    if (!extension || !ALLOWED_EXTENSIONS.has(extension)) {
      this.resetAnalysisState();
      this.selectedFile.set(null);
      this.fileError.set('Formato no permitido');
      this.notification.error('Formato no permitido');
      return;
    }

    if (file.size <= 0) {
      this.resetAnalysisState();
      this.selectedFile.set(null);
      this.fileError.set('Archivo vacío');
      this.notification.error('Error al registrar');
      return;
    }

    if (file.size > MAX_UPLOAD_BYTES) {
      this.resetAnalysisState();
      this.selectedFile.set(null);
      this.fileError.set('Archivo demasiado grande');
      this.notification.error('Archivo demasiado grande');
      return;
    }

    this.resetAnalysisState();
    this.fileError.set(null);
    this.submitError.set(null);
    this.selectedFile.set(file);

    if (!this.userEditedFields.has('nombre') || !this.form.controls.nombre.value.trim()) {
      const baseName = file.name.replace(/\.[^/.]+$/, '').slice(0, 200);
      this.applyWithGuard(() => {
        this.form.controls.nombre.setValue(baseName);
      });
    }

    if (ANALYZABLE_EXTENSIONS.has(extension)) {
      this.iniciarAnalisis(file);
    }
  }

  private iniciarAnalisis(file: File): void {
    this.activeAnalysisSub?.unsubscribe();
    this.analyzing.set(true);
    this.analysisError.set(null);

    this.activeAnalysisSub = this.documentoService
      .analizarArchivo(file)
      .pipe(finalize(() => this.analyzing.set(false)))
      .subscribe({
        next: (response) => {
          this.aplicarSugerencias(response);
        },
        error: (error: unknown) => {
          this.analysisId.set(null);
          this.analysisResult.set(null);
          this.analysisError.set(this.resolveAnalysisError(error));
        },
      });
  }

  private aplicarSugerencias(res: DocumentoMetadataSugeridaResponse): void {
    this.analysisId.set(res.analysisId);
    this.analysisResult.set(res);

    const nextSuggested = new Set<string>();

    this.applyWithGuard(() => {
      if (this.applyCategorySuggestion(res.categoriaSugeridaCodigo)) {
        nextSuggested.add('categoriaId');
      }

      if (!this.userEditedFields.has('numeroDocumento') && res.numeroDocumento) {
        this.form.controls.numeroDocumento.setValue(res.numeroDocumento.slice(0, 80));
        nextSuggested.add('numeroDocumento');
      }

      if (!this.userEditedFields.has('proveedor') && res.razonSocialEmisor) {
        this.form.controls.proveedor.setValue(res.razonSocialEmisor.slice(0, 180));
        nextSuggested.add('proveedor');
      }

      if (!this.userEditedFields.has('rucEmisor') && res.rucEmisor) {
        this.form.controls.rucEmisor.setValue(res.rucEmisor);
        nextSuggested.add('rucEmisor');
      }

      if (!this.userEditedFields.has('fechaDocumento') && res.fechaEmision) {
        this.form.controls.fechaDocumento.setValue(res.fechaEmision);
        nextSuggested.add('fechaDocumento');
      }

      if (!this.userEditedFields.has('nombre')) {
        const suggestedTitle = this.buildSuggestedTitle(res);
        if (suggestedTitle) {
          this.form.controls.nombre.setValue(suggestedTitle);
          nextSuggested.add('nombre');
        }
      }

      this.applySuggestedMetadataRows(res);
    });

    this.suggestedFields.set(nextSuggested);
  }

  private applyCategorySuggestion(categoriaCodigo: string | null): boolean {
    if (!categoriaCodigo || this.userEditedFields.has('categoriaId')) {
      return false;
    }
    const found = this.categorias().find((cat) => cat.codigo === categoriaCodigo);
    if (!found) {
      return false;
    }
    this.form.controls.categoriaId.setValue(found.id);
    return true;
  }

  private applySuggestedMetadataRows(res: DocumentoMetadataSugeridaResponse): void {
    // Elimina sugerencias previas no modificadas por el usuario antes de aplicar las nuevas
    for (let i = this.metadatosArray.length - 1; i >= 0; i--) {
      const clave = String(this.metadatosArray.at(i).get('clave')?.value ?? '').trim().toLowerCase();
      if (clave && this.suggestedMetaKeys.has(clave) && !this.userEditedMetaKeys.has(clave)) {
        this.metadatosArray.removeAt(i);
        this.suggestedMetaKeys.delete(clave);
      }
    }

    const candidates: Array<[string, string | null]> = [
      ['Tipo de comprobante', res.tipoDocumentoDetectado ? (DOC_TYPE_LABELS[res.tipoDocumentoDetectado] ?? res.tipoDocumentoDetectado) : null],
      ['Moneda', res.moneda],
      ['Base imponible', res.baseImponible !== null ? res.baseImponible.toFixed(2) : null],
      ['IGV', res.igv !== null ? res.igv.toFixed(2) : null],
      ['Importe total', res.importeTotal !== null ? res.importeTotal.toFixed(2) : null],
      ['Cliente', res.clienteNombre],
      [
        'Documento cliente',
        res.clienteNumeroDocumento
          ? `${res.clienteTipoDocumento ?? 'DOC'}: ${res.clienteNumeroDocumento}`
          : null,
      ],
    ];

    const existingKeys = new Set<string>();
    for (let i = 0; i < this.metadatosArray.length; i++) {
      const k = String(this.metadatosArray.at(i).get('clave')?.value ?? '').trim().toLowerCase();
      if (k) {
        existingKeys.add(k);
      }
    }

    let added = false;
    for (const [label, value] of candidates) {
      if (!value) {
        continue;
      }
      const keyLower = label.toLowerCase();
      if (this.userEditedMetaKeys.has(keyLower) || existingKeys.has(keyLower)) {
        continue;
      }
      this.appendMetadataRow(label, value, true);
      this.suggestedMetaKeys.add(keyLower);
      added = true;
    }

    if (added) {
      this.extraPanelExpanded.set(true);
    }
  }

  private appendMetadataRow(clave: string, valor: string, isSuggested: boolean): void {
    const group = this.fb.nonNullable.group({
      clave: [clave],
      valor: [valor],
    });
    group.valueChanges.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => {
      if (this.applyingSuggestions) {
        return;
      }
      const k = String(group.controls.clave.value ?? '').trim().toLowerCase();
      if (k) {
        this.userEditedMetaKeys.add(k);
      } else if (isSuggested && clave) {
        this.userEditedMetaKeys.add(clave.toLowerCase());
      }
    });
    this.metadatosArray.push(group);
  }

  private buildSuggestedTitle(res: DocumentoMetadataSugeridaResponse): string | null {
    if (!res.numeroDocumento && !res.razonSocialEmisor) {
      return null;
    }
    const tipo = res.tipoDocumentoDetectado
      ? DOC_TYPE_LABELS[res.tipoDocumentoDetectado] ?? res.tipoDocumentoDetectado
      : 'Comprobante';
    const parts = [tipo, res.numeroDocumento, res.razonSocialEmisor].filter(
      (part): part is string => Boolean(part && part.trim()),
    );
    return parts.join(' - ').slice(0, 200);
  }

  private resetAnalysisState(): void {
    this.activeAnalysisSub?.unsubscribe();
    this.activeAnalysisSub = null;
    this.analyzing.set(false);
    this.analysisId.set(null);
    this.analysisResult.set(null);
    this.analysisError.set(null);
    this.suggestedFields.set(new Set());
  }

  private clearFieldSuggestion(field: string): void {
    if (!this.suggestedFields().has(field)) {
      return;
    }
    const next = new Set(this.suggestedFields());
    next.delete(field);
    this.suggestedFields.set(next);
  }

  private applyWithGuard(fn: () => void): void {
    this.applyingSuggestions = true;
    try {
      fn();
    } finally {
      this.applyingSuggestions = false;
    }
  }

  private enviarRegistro(confirmarDuplicado: boolean): void {
    const file = this.selectedFile();
    if (!file) {
      return;
    }

    this.activeUploadSub?.unsubscribe();
    this.uploading.set(true);
    this.uploadProgress.set(0);
    this.submitError.set(null);

    const metadata = this.buildMetadataPayload();

    this.activeUploadSub = this.documentoService
      .registrarConArchivo(metadata, file, {
        confirmarDuplicado,
        analysisId: this.analysisId(),
      })
      .subscribe({
        next: (event) => {
          if (event.type === HttpEventType.UploadProgress) {
            const total = event.total ?? file.size;
            const percent = total > 0 ? Math.min(100, Math.round((100 * event.loaded) / total)) : 0;
            this.uploadProgress.set(percent);
          } else if (event.type === HttpEventType.Response) {
            this.uploading.set(false);
            this.uploadProgress.set(100);
            this.notification.success('Documento registrado');
            void this.router.navigate(['/documentos']);
          }
        },
        error: (error: unknown) => {
          this.uploading.set(false);
          this.uploadProgress.set(0);
          this.handleUploadError(error);
        },
      });
  }

  private handleUploadError(error: unknown): void {
    if (error instanceof HttpErrorResponse) {
      if (error.status === 409) {
        const warning = error.error as Partial<DuplicateFileWarningResponse> | null;
        if (warning?.duplicadoDetectado) {
          this.notification.warning('Documento duplicado');
          const visibles = warning.documentosCoincidentesVisibles ?? [];
          const dialogData: ConfirmDialogData = {
            title: 'Este archivo ya existe.',
            message: '¿Continuar con el registro independiente?',
            details: visibles.length > 0 ? visibles : undefined,
            confirmText: 'Continuar',
            cancelText: 'Cancelar',
            tone: 'warning',
            icon: 'content_copy',
          };

          this.dialog
            .open(ConfirmDialogComponent, { data: dialogData, width: '440px' })
            .afterClosed()
            .subscribe((confirmed) => {
              if (confirmed) {
                this.enviarRegistro(true);
              }
            });
          return;
        }
      }

      if (error.status === 413) {
        this.submitError.set('Archivo demasiado grande');
        this.notification.error('Archivo demasiado grande');
        return;
      }

      const apiError = error.error as Partial<ApiError> | null;
      const msg = apiError?.message?.trim() || 'Error al registrar';
      this.submitError.set(msg);
      this.notification.error(msg);
      return;
    }

    this.submitError.set('Error al registrar');
    this.notification.error('Error al registrar');
  }

  private resolveAnalysisError(error: unknown): string {
    if (error instanceof HttpErrorResponse) {
      const apiErr = error.error as Partial<ApiError> | null;
      if (apiErr?.message?.trim()) {
        return apiErr.message.trim();
      }
    }
    return 'No se pudo analizar el documento. Puedes completar los datos manualmente.';
  }

  private buildMetadataPayload(): DocumentoCreateRequest {
    const raw = this.form.getRawValue();
    const departamentoId = this.isAdminTi()
      ? raw.departamentoId!
      : this.userDepartment()?.id ?? raw.departamentoId!;

    const metadatosObj: Record<string, string> = {};
    for (const pair of raw.metadatosPares as Array<{ clave: string; valor: string }>) {
      const key = pair.clave?.trim();
      const val = pair.valor?.trim();
      if (key && val) {
        metadatosObj[key] = val;
      }
    }
    const metadatosExtra =
      Object.keys(metadatosObj).length > 0 ? JSON.stringify(metadatosObj) : null;

    const permisos = this.canManagePermissions() ? this.permisosIniciales() : [];

    return {
      nombre: raw.nombre.trim(),
      descripcion: raw.descripcion.trim() || null,
      categoriaId: raw.categoriaId!,
      departamentoId,
      fechaDocumento: raw.fechaDocumento,
      numeroDocumento: this.showNumberField() ? raw.numeroDocumento.trim() || null : null,
      proveedor: this.showCommercialFields() ? raw.proveedor.trim() || null : null,
      rucEmisor: this.showCommercialFields() ? raw.rucEmisor.trim() || null : null,
      nivelConfidencialidad: raw.nivelConfidencialidad,
      origenRegistro: raw.origenRegistro,
      conservarOriginalFisico: raw.conservarOriginalFisico,
      ubicacionFisica: raw.conservarOriginalFisico ? raw.ubicacionFisica.trim() || null : null,
      metadatosExtra,
      etiquetaIds: raw.etiquetaIds.length > 0 ? raw.etiquetaIds : null,
      permisosIniciales: permisos.length > 0 ? permisos : null,
    };
  }

  private extractExtension(fileName: string): string {
    const lastDot = fileName.lastIndexOf('.');
    if (lastDot < 0 || lastDot === fileName.length - 1) {
      return '';
    }
    return fileName.slice(lastDot + 1).toLowerCase();
  }

  private todayIsoDate(): string {
    const now = new Date();
    const year = now.getFullYear();
    const month = String(now.getMonth() + 1).padStart(2, '0');
    const day = String(now.getDate()).padStart(2, '0');
    return `${year}-${month}-${day}`;
  }
}
