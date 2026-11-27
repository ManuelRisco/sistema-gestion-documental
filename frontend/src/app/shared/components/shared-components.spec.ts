import { TestBed } from '@angular/core/testing';
import { MAT_DIALOG_DATA, MatDialogRef } from '@angular/material/dialog';
import { vi } from 'vitest';
import {
  ConfirmDialogComponent,
  ConfirmDialogData,
} from './confirm-dialog/confirm-dialog.component';
import { EmptyStateComponent } from './empty-state/empty-state.component';
import { LoadingStateComponent } from './loading-state/loading-state.component';
import { StatusBadgeComponent } from './status-badge/status-badge.component';

describe('Componentes compartidos', () => {
  it('StatusBadgeComponent debería renderizar etiqueta y variante', () => {
    const fixture = TestBed.createComponent(StatusBadgeComponent);
    fixture.componentRef.setInput('label', 'ACTIVO');
    fixture.componentRef.setInput('variant', 'success');
    fixture.componentRef.setInput('icon', 'check_circle');
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('ACTIVO');
    expect(el.querySelector('.tf-status-badge--success')).toBeTruthy();
  });

  it('EmptyStateComponent debería emitir actionClicked al pulsar la acción', () => {
    const fixture = TestBed.createComponent(EmptyStateComponent);
    fixture.componentRef.setInput('title', 'Sin documentos');
    fixture.componentRef.setInput('description', 'No se encontraron registros');
    fixture.componentRef.setInput('actionLabel', 'Reintentar');
    fixture.detectChanges();

    let clicked = false;
    fixture.componentInstance.actionClicked.subscribe(() => {
      clicked = true;
    });

    const button = (fixture.nativeElement as HTMLElement).querySelector('button');
    expect(button?.textContent).toContain('Reintentar');
    button?.click();
    expect(clicked).toBe(true);
  });

  it('LoadingStateComponent debería renderizar el spinner con rol accesible status', () => {
    const fixture = TestBed.createComponent(LoadingStateComponent);
    fixture.componentRef.setInput('message', 'Procesando solicitud...');
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    const status = el.querySelector('[role="status"]');
    expect(status).toBeTruthy();
    expect(status?.textContent).toContain('Procesando solicitud...');
  });

  it('ConfirmDialogComponent debería cerrar con true al confirmar y false al cancelar', async () => {
    const closeSpy = vi.fn();
    const dialogData: ConfirmDialogData = {
      title: 'Confirmar archivo duplicado',
      message: 'El contenido SHA-256 ya existe.',
      details: ['DOC-CONT-2026-0001'],
      confirmText: 'Registrar de todas formas',
      cancelText: 'Cancelar',
      tone: 'warning',
    };

    await TestBed.configureTestingModule({
      imports: [ConfirmDialogComponent],
      providers: [
        { provide: MAT_DIALOG_DATA, useValue: dialogData },
        { provide: MatDialogRef, useValue: { close: closeSpy } },
      ],
    }).compileComponents();

    const fixture = TestBed.createComponent(ConfirmDialogComponent);
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    expect(el.textContent).toContain('Confirmar archivo duplicado');
    expect(el.textContent).toContain('DOC-CONT-2026-0001');

    const buttons = el.querySelectorAll('button');
    buttons[0].click();
    expect(closeSpy).toHaveBeenCalledWith(false);

    buttons[1].click();
    expect(closeSpy).toHaveBeenCalledWith(true);
  });
});
