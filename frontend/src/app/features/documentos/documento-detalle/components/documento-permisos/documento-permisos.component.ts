import { DatePipe } from '@angular/common';
import {
  ChangeDetectionStrategy,
  Component,
  OnInit,
  computed,
  inject,
  input,
  output,
  signal,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import {
  AbstractControl,
  FormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  ValidatorFn,
  Validators,
} from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MatDialog, MatDialogModule } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatRadioModule } from '@angular/material/radio';
import { MatSelectModule } from '@angular/material/select';
import { MatTableModule } from '@angular/material/table';
import { catchError, finalize, forkJoin, of } from 'rxjs';
import {
  DepartamentoResponse,
  DocumentoPermisoRequest,
  DocumentoPermisoResponse,
  NivelConfidencialidad,
  UsuarioDestinatarioResponse,
} from '../../../../../core/models';
import { AuthService } from '../../../../../core/services/auth.service';
import { CatalogoService } from '../../../../../core/services/catalogo.service';
import { DocumentoService } from '../../../../../core/services/documento.service';
import { NotificationService } from '../../../../../core/services/notification.service';
import {
  ConfirmDialogComponent,
  ConfirmDialogData,
  EmptyStateComponent,
  LoadingStateComponent,
} from '../../../../../shared';

const atLeastOnePermissionValidator: ValidatorFn = (
  group: AbstractControl,
): ValidationErrors | null => {
  const ver = group.get('puedeVer')?.value === true;
  const descargar = group.get('puedeDescargar')?.value === true;
  const editar = group.get('puedeEditar')?.value === true;
  return ver || descargar || editar ? null : { sinPermisoSeleccionado: true };
};

@Component({
  selector: 'app-documento-permisos',
  standalone: true,
  imports: [
    DatePipe,
    ReactiveFormsModule,
    MatButtonModule,
    MatCheckboxModule,
    MatDialogModule,
    MatFormFieldModule,
    MatIconModule,
    MatInputModule,
    MatRadioModule,
    MatSelectModule,
    MatTableModule,
    LoadingStateComponent,
    EmptyStateComponent,
  ],
  templateUrl: './documento-permisos.component.html',
  styleUrl: './documento-permisos.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DocumentoPermisosComponent implements OnInit {
  private readonly fb = inject(FormBuilder);
  private readonly documentoService = inject(DocumentoService);
  private readonly catalogoService = inject(CatalogoService);
  private readonly authService = inject(AuthService);
  private readonly notification = inject(NotificationService);
  private readonly dialog = inject(MatDialog);

  readonly documentoId = input<number | null>(null);
  readonly registradoPorId = input<number | null>(null);
  readonly nivelConfidencialidad = input<NivelConfidencialidad | null>(null);
  readonly permisosDraftChange = output<DocumentoPermisoRequest[]>();

  private draftSeq = -1;

  protected readonly loading = signal(true);
  protected readonly submitting = signal(false);
  protected readonly permisos = signal<DocumentoPermisoResponse[]>([]);
  protected readonly usuarios = signal<UsuarioDestinatarioResponse[]>([]);
  protected readonly departamentos = signal<DepartamentoResponse[]>([]);
  protected readonly editingPermisoId = signal<number | null>(null);

  protected readonly currentUserId = computed(() => this.authService.user()?.id ?? null);
  protected readonly usuariosDisponibles = computed(() => {
    const selfId = this.currentUserId();
    return selfId === null ? this.usuarios() : this.usuarios().filter((u) => u.id !== selfId);
  });
  protected readonly isDraftMode = computed(() => this.documentoId() === null);
  protected readonly isEditing = computed(() => this.editingPermisoId() !== null);
  protected readonly displayedColumns = computed(() =>
    this.isDraftMode()
      ? ['destinatario', 'permisos', 'expira', 'acciones']
      : ['destinatario', 'permisos', 'expira', 'otorgadoPor', 'acciones'],
  );

  protected readonly form = this.fb.nonNullable.group(
    {
      tipoDestinatario: ['USUARIO' as 'USUARIO' | 'DEPARTAMENTO'],
      usuarioId: [null as number | null, [Validators.required]],
      departamentoId: [null as number | null],
      puedeVer: [true],
      puedeDescargar: [true],
      puedeEditar: [false],
      expiraEn: [''],
      motivo: ['', [Validators.maxLength(255)]],
    },
    { validators: [atLeastOnePermissionValidator] },
  );

  constructor() {
    this.form.controls.tipoDestinatario.valueChanges
      .pipe(takeUntilDestroyed())
      .subscribe((tipo) => this.actualizarReglaXor(tipo));
  }

  ngOnInit(): void {
    this.cargarDatos();
  }

  protected otorgar(): void {
    if (this.form.invalid || this.submitting()) {
      this.form.markAllAsTouched();
      return;
    }

    const payload = this.buildPayload();
    const editingId = this.editingPermisoId();
    const docId = this.documentoId();

    if (docId === null) {
      this.guardarEnBorrador(payload, editingId);
      return;
    }

    this.submitting.set(true);
    const request$ =
      editingId !== null
        ? this.documentoService.actualizarPermiso(docId, editingId, payload)
        : this.documentoService.otorgarPermiso(docId, payload);

    request$.pipe(finalize(() => this.submitting.set(false))).subscribe({
      next: () => {
        this.notification.success(editingId !== null ? 'Permiso actualizado' : 'Permiso otorgado');
        this.editingPermisoId.set(null);
        this.resetearFormulario();
        this.recargarPermisos(docId);
      },
      error: () => {
        // httpErrorInterceptor notifica errores HTTP del servidor
      },
    });
  }

  protected iniciarEdicion(permiso: DocumentoPermisoResponse): void {
    if (!this.canModifyPermiso(permiso)) {
      return;
    }
    const tipo: 'USUARIO' | 'DEPARTAMENTO' =
      permiso.usuarioId !== null ? 'USUARIO' : 'DEPARTAMENTO';

    this.editingPermisoId.set(permiso.id);
    this.form.controls.tipoDestinatario.setValue(tipo, { emitEvent: false });
    this.actualizarReglaXor(tipo);
    this.form.patchValue({
      usuarioId: permiso.usuarioId,
      departamentoId: permiso.departamentoId,
      puedeVer: permiso.puedeVer,
      puedeDescargar: permiso.puedeDescargar,
      puedeEditar: permiso.puedeEditar,
      expiraEn: this.toDatetimeLocalInput(permiso.expiraEn),
      motivo: permiso.motivo ?? '',
    });
    this.form.markAsPristine();
    this.form.markAsUntouched();
  }

  protected cancelarEdicion(): void {
    this.editingPermisoId.set(null);
    this.resetearFormulario();
  }

  protected revocar(permiso: DocumentoPermisoResponse): void {
    if (!this.canModifyPermiso(permiso)) {
      return;
    }
    const docId = this.documentoId();
    if (docId === null) {
      this.permisos.update((items) => items.filter((item) => item.id !== permiso.id));
      if (this.editingPermisoId() === permiso.id) {
        this.cancelarEdicion();
      }
      this.emitDraftPermissions();
      this.notification.success('Permiso quitado');
      return;
    }

    const destinatario = permiso.username
      ? `@${permiso.username}`
      : permiso.departamentoNombre ?? 'destinatario';

    const dialogData: ConfirmDialogData = {
      title: 'Revocar permiso',
      message: `¿Revocar el permiso asignado a ${destinatario}?`,
      confirmText: 'Revocar',
      cancelText: 'Cancelar',
      tone: 'danger',
      icon: 'lock_open',
    };

    this.dialog
      .open(ConfirmDialogComponent, { data: dialogData, width: '400px' })
      .afterClosed()
      .subscribe((confirmed) => {
        if (!confirmed) {
          return;
        }
        this.documentoService.revocarPermiso(docId, permiso.id).subscribe({
          next: () => {
            this.notification.success('Permiso revocado');
            this.permisos.update((items) => items.filter((item) => item.id !== permiso.id));
            if (this.editingPermisoId() === permiso.id) {
              this.cancelarEdicion();
            }
          },
        });
      });
  }

  protected getProteccionLabel(permiso: DocumentoPermisoResponse): string | null {
    if (this.isDraftMode() || permiso.usuarioId === null) {
      return null;
    }
    const creadorId = this.registradoPorId();
    const nivel = this.nivelConfidencialidad();
    const esNivelProtegido =
      nivel === null || nivel === 'CONFIDENCIAL' || nivel === 'RESTRINGIDO';
    if (creadorId !== null && permiso.usuarioId === creadorId && esNivelProtegido) {
      return 'Creador';
    }
    if (this.currentUserId() !== null && permiso.usuarioId === this.currentUserId()) {
      return 'Propio';
    }
    return null;
  }

  protected canModifyPermiso(permiso: DocumentoPermisoResponse): boolean {
    return this.getProteccionLabel(permiso) === null;
  }

  protected formatPermisos(permiso: DocumentoPermisoResponse): string {
    const list: string[] = [];
    if (permiso.puedeVer) {
      list.push('Ver');
    }
    if (permiso.puedeDescargar) {
      list.push('Descargar');
    }
    if (permiso.puedeEditar) {
      list.push('Editar');
    }
    return list.join(' · ');
  }

  private buildPayload(): DocumentoPermisoRequest {
    const raw = this.form.getRawValue();
    const isUsuario = raw.tipoDestinatario === 'USUARIO';
    const expira = raw.expiraEn.trim();
    return {
      usuarioId: isUsuario ? raw.usuarioId : null,
      departamentoId: isUsuario ? null : raw.departamentoId,
      puedeVer: raw.puedeVer,
      puedeDescargar: raw.puedeDescargar,
      puedeEditar: raw.puedeEditar,
      motivo: raw.motivo.trim() || null,
      expiraEn: expira ? (expira.length === 16 ? `${expira}:00` : expira) : null,
    };
  }

  private guardarEnBorrador(payload: DocumentoPermisoRequest, editingId: number | null): void {
    if (payload.usuarioId != null && payload.usuarioId === this.currentUserId()) {
      this.notification.warning('No puedes asignarte permisos a ti mismo');
      return;
    }
    const current = this.permisos();
    const sameRecipient = (p: DocumentoPermisoResponse): boolean =>
      payload.usuarioId != null
        ? p.usuarioId === payload.usuarioId
        : p.departamentoId === payload.departamentoId;

    if (editingId !== null) {
      const conflicto = current.find((p) => p.id !== editingId && sameRecipient(p));
      if (conflicto) {
        this.notification.warning('Ya existe un permiso para ese destinatario');
        return;
      }
      const updated = this.toDraftPermisoResponse(editingId, payload);
      this.permisos.set(current.map((p) => (p.id === editingId ? updated : p)));
      this.editingPermisoId.set(null);
      this.resetearFormulario();
      this.emitDraftPermissions();
      this.notification.success('Permiso actualizado');
      return;
    }

    const existing = current.find(sameRecipient);
    if (existing) {
      const updated = this.toDraftPermisoResponse(existing.id, payload);
      this.permisos.set(current.map((p) => (p.id === existing.id ? updated : p)));
      this.resetearFormulario();
      this.emitDraftPermissions();
      this.notification.success('Permiso actualizado');
      return;
    }

    const added = this.toDraftPermisoResponse(this.draftSeq--, payload);
    this.permisos.set([added, ...current]);
    this.resetearFormulario();
    this.emitDraftPermissions();
    this.notification.success('Permiso agregado');
  }

  private toDraftPermisoResponse(
    id: number,
    payload: DocumentoPermisoRequest,
  ): DocumentoPermisoResponse {
    const user =
      payload.usuarioId != null
        ? this.usuarios().find((u) => u.id === payload.usuarioId) ?? null
        : null;
    const dept =
      payload.departamentoId != null
        ? this.departamentos().find((d) => d.id === payload.departamentoId) ?? null
        : null;

    return {
      id,
      documentoId: 0,
      usuarioId: payload.usuarioId ?? null,
      username: user?.username ?? null,
      departamentoId: payload.departamentoId ?? null,
      departamentoNombre: dept?.nombre ?? null,
      puedeVer: payload.puedeVer ?? true,
      puedeDescargar: payload.puedeDescargar ?? true,
      puedeEditar: payload.puedeEditar ?? false,
      motivo: payload.motivo ?? null,
      otorgadoPorUsername: '',
      expiraEn: payload.expiraEn ?? null,
      activo: true,
      creadoEn: '',
    };
  }

  private emitDraftPermissions(): void {
    const requests: DocumentoPermisoRequest[] = this.permisos().map((p) => ({
      usuarioId: p.usuarioId,
      departamentoId: p.departamentoId,
      puedeVer: p.puedeVer,
      puedeDescargar: p.puedeDescargar,
      puedeEditar: p.puedeEditar,
      motivo: p.motivo,
      expiraEn: p.expiraEn,
    }));
    this.permisosDraftChange.emit(requests);
  }

  private resetearFormulario(): void {
    this.form.controls.tipoDestinatario.setValue('USUARIO', { emitEvent: false });
    this.actualizarReglaXor('USUARIO');
    this.form.reset({
      tipoDestinatario: 'USUARIO',
      usuarioId: null,
      departamentoId: null,
      puedeVer: true,
      puedeDescargar: true,
      puedeEditar: false,
      expiraEn: '',
      motivo: '',
    });
    this.form.markAsPristine();
    this.form.markAsUntouched();
  }

  private toDatetimeLocalInput(value: string | null): string {
    if (!value) {
      return '';
    }
    return value.length >= 16 ? value.slice(0, 16) : value;
  }

  private actualizarReglaXor(tipo: 'USUARIO' | 'DEPARTAMENTO'): void {
    const usuarioCtrl = this.form.controls.usuarioId;
    const deptoCtrl = this.form.controls.departamentoId;

    if (tipo === 'USUARIO') {
      deptoCtrl.setValue(null, { emitEvent: false });
      deptoCtrl.clearValidators();
      usuarioCtrl.setValidators([Validators.required]);
    } else {
      usuarioCtrl.setValue(null, { emitEvent: false });
      usuarioCtrl.clearValidators();
      deptoCtrl.setValidators([Validators.required]);
    }
    usuarioCtrl.updateValueAndValidity({ emitEvent: false });
    deptoCtrl.updateValueAndValidity({ emitEvent: false });
  }

  private cargarDatos(): void {
    const docId = this.documentoId();
    this.loading.set(true);

    if (docId === null) {
      forkJoin({
        usuarios: this.documentoService
          .listarDestinatariosUsuariosRegistro()
          .pipe(catchError(() => of([] as UsuarioDestinatarioResponse[]))),
        departamentos: this.catalogoService
          .listarDepartamentos(true)
          .pipe(catchError(() => of([] as DepartamentoResponse[]))),
      })
        .pipe(finalize(() => this.loading.set(false)))
        .subscribe(({ usuarios, departamentos }) => {
          this.usuarios.set(usuarios);
          this.departamentos.set(departamentos);
        });
      return;
    }

    forkJoin({
      permisos: this.documentoService
        .listarPermisos(docId)
        .pipe(catchError(() => of([] as DocumentoPermisoResponse[]))),
      usuarios: this.documentoService
        .listarDestinatariosUsuarios(docId)
        .pipe(catchError(() => of([] as UsuarioDestinatarioResponse[]))),
      departamentos: this.catalogoService
        .listarDepartamentos(true)
        .pipe(catchError(() => of([] as DepartamentoResponse[]))),
    })
      .pipe(finalize(() => this.loading.set(false)))
      .subscribe(({ permisos, usuarios, departamentos }) => {
        this.permisos.set(permisos);
        this.usuarios.set(usuarios);
        this.departamentos.set(departamentos);
      });
  }

  private recargarPermisos(docId: number): void {
    this.documentoService.listarPermisos(docId).subscribe({
      next: (items) => this.permisos.set(items),
    });
  }
}
