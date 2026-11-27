import { vi } from 'vitest';

// Aumenta el límite por prueba para tolerar compilación inicial de Angular Material en paralelo en Windows.
vi.setConfig({ testTimeout: 15000 });
