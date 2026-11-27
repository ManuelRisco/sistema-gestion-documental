import { Pipe, PipeTransform } from '@angular/core';

const SIZE_UNITS = ['B', 'KB', 'MB', 'GB', 'TB'] as const;

@Pipe({
  name: 'fileSize',
  standalone: true,
})
export class FileSizePipe implements PipeTransform {
  transform(bytes: number | null | undefined, decimals = 2): string {
    if (bytes === null || bytes === undefined || !Number.isFinite(bytes) || bytes <= 0) {
      return '0 B';
    }

    const k = 1024;
    const safeDecimals = Math.max(0, Math.floor(decimals));
    const unitIndex = Math.min(
      Math.floor(Math.log(bytes) / Math.log(k)),
      SIZE_UNITS.length - 1,
    );

    if (unitIndex === 0) {
      return `${Math.round(bytes)} B`;
    }

    const value = bytes / Math.pow(k, unitIndex);
    return `${value.toFixed(safeDecimals)} ${SIZE_UNITS[unitIndex]}`;
  }
}
