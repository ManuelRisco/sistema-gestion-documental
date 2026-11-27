import { Injectable, inject } from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';

@Injectable({ providedIn: 'root' })
export class NotificationService {
  private readonly snackBar = inject(MatSnackBar);

  success(message: string, duration = 3500): void {
    this.open(message, 'tf-snack-success', duration);
  }

  warning(message: string, duration = 4500): void {
    this.open(message, 'tf-snack-warning', duration);
  }

  error(message: string, duration = 5500): void {
    this.open(message, 'tf-snack-error', duration);
  }

  info(message: string, duration = 3500): void {
    this.open(message, undefined, duration);
  }

  private open(message: string, panelClass?: string, duration = 4000): void {
    this.snackBar.open(message, 'Cerrar', {
      duration,
      horizontalPosition: 'end',
      verticalPosition: 'top',
      panelClass: panelClass ? [panelClass] : undefined,
    });
  }
}
