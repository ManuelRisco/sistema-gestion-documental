import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { NAV_SECTION_LABELS, NavItem, NavSection } from '../navigation.config';

interface NavGroup {
  section: NavSection;
  label: string;
  items: NavItem[];
}

const SECTION_ORDER: readonly NavSection[] = ['principal', 'administracion', 'cuenta'];

@Component({
  selector: 'app-sidebar',
  standalone: true,
  imports: [RouterLink, RouterLinkActive, MatIconModule, MatTooltipModule],
  templateUrl: './sidebar.component.html',
  styleUrl: './sidebar.component.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SidebarComponent {
  readonly items = input.required<readonly NavItem[]>();
  readonly collapsed = input<boolean>(false);
  readonly isMobile = input<boolean>(false);

  readonly itemSelected = output<void>();
  readonly toggleCollapse = output<void>();

  protected readonly isCompact = computed(() => this.collapsed() && !this.isMobile());

  protected readonly groups = computed<NavGroup[]>(() => {
    const all = this.items();
    return SECTION_ORDER.map((section) => ({
      section,
      label: NAV_SECTION_LABELS[section],
      items: all.filter((item) => item.section === section),
    })).filter((group) => group.items.length > 0);
  });

  protected onItemClick(): void {
    this.itemSelected.emit();
  }
}
