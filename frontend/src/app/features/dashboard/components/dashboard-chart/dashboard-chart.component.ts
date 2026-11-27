import {
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  effect,
  inject,
  input,
  viewChild,
} from '@angular/core';
import {
  ArcElement,
  BarController,
  BarElement,
  CategoryScale,
  Chart,
  ChartConfiguration,
  DoughnutController,
  Legend,
  LinearScale,
  Tooltip,
} from 'chart.js';
import { DashboardAgrupacionItem } from '../../../../core/models';

Chart.register(
  BarController,
  BarElement,
  DoughnutController,
  ArcElement,
  CategoryScale,
  LinearScale,
  Tooltip,
  Legend,
);

const CHART_PALETTE = [
  '#1B4D7E',
  '#0EA5E9',
  '#0F2A4A',
  '#38BDF8',
  '#64748B',
  '#0284C7',
  '#334155',
];

@Component({
  selector: 'app-dashboard-chart',
  standalone: true,
  templateUrl: './dashboard-chart.component.html',
  styleUrl: './dashboard-chart.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class DashboardChartComponent {
  private readonly destroyRef = inject(DestroyRef);
  private readonly canvasRef = viewChild<ElementRef<HTMLCanvasElement>>('chartCanvas');
  private chartInstance: Chart<'bar' | 'doughnut'> | null = null;

  readonly title = input.required<string>();
  readonly type = input.required<'bar' | 'doughnut'>();
  readonly items = input.required<readonly DashboardAgrupacionItem[]>();

  constructor() {
    this.destroyRef.onDestroy(() => this.destroyChart());

    effect(() => {
      const canvas = this.canvasRef()?.nativeElement;
      const chartType = this.type();
      const dataItems = this.items();

      if (!canvas || dataItems.length === 0) {
        this.destroyChart();
        return;
      }

      const ctx = this.tryGet2dContext(canvas);
      if (!ctx) {
        return;
      }

      this.destroyChart();
      this.chartInstance =
        chartType === 'bar'
          ? new Chart(ctx, this.buildBarConfig(dataItems))
          : new Chart(ctx, this.buildDoughnutConfig(dataItems));
    });
  }

  private tryGet2dContext(canvas: HTMLCanvasElement): CanvasRenderingContext2D | null {
    if (typeof navigator !== 'undefined' && /jsdom/i.test(navigator.userAgent)) {
      return null;
    }
    try {
      return canvas.getContext('2d');
    } catch {
      return null;
    }
  }

  private buildBarConfig(
    items: readonly DashboardAgrupacionItem[],
  ): ChartConfiguration<'bar'> {
    return {
      type: 'bar',
      data: {
        labels: items.map((item) => item.nombre),
        datasets: [
          {
            data: items.map((item) => item.total),
            backgroundColor: '#1B4D7E',
            borderRadius: 6,
            maxBarThickness: 38,
          },
        ],
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        plugins: {
          legend: { display: false },
        },
        scales: {
          x: {
            grid: { display: false },
            ticks: { color: '#475569', font: { size: 12 } },
          },
          y: {
            beginAtZero: true,
            ticks: { precision: 0, color: '#64748B', font: { size: 12 } },
            grid: { color: '#E2E8F0' },
          },
        },
      },
    };
  }

  private buildDoughnutConfig(
    items: readonly DashboardAgrupacionItem[],
  ): ChartConfiguration<'doughnut'> {
    const colors = items.map((_, index) => CHART_PALETTE[index % CHART_PALETTE.length]);
    return {
      type: 'doughnut',
      data: {
        labels: items.map((item) => item.nombre),
        datasets: [
          {
            data: items.map((item) => item.total),
            backgroundColor: colors,
            borderColor: '#FFFFFF',
            borderWidth: 2,
          },
        ],
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        cutout: '64%',
        plugins: {
          legend: {
            position: 'bottom',
            labels: {
              usePointStyle: true,
              boxWidth: 8,
              padding: 14,
              color: '#334155',
              font: { size: 12 },
            },
          },
        },
      },
    };
  }

  private destroyChart(): void {
    if (this.chartInstance) {
      this.chartInstance.destroy();
      this.chartInstance = null;
    }
  }
}
