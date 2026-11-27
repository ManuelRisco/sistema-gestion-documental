import { splitHighlightSegments } from './highlight-segments';

describe('splitHighlightSegments', () => {
  it('debería resaltar términos múltiples sin sensibilidad a mayúsculas', () => {
    const segments = splitHighlightSegments(
      'Factura electrónica Tecnofilm por POLIPROPILENO laminado',
      'polipropileno tecnofilm',
    );

    expect(segments.filter((s) => s.highlight).map((s) => s.text)).toEqual([
      'Tecnofilm',
      'POLIPROPILENO',
    ]);
    expect(segments.map((s) => s.text).join('')).toBe(
      'Factura electrónica Tecnofilm por POLIPROPILENO laminado',
    );
  });

  it('debería escapar caracteres especiales de regex sin lanzar errores', () => {
    const segments = splitHighlightSegments('Total (S/) 150.00 [IGV]', '(S/) [IGV]');

    expect(segments.filter((s) => s.highlight).map((s) => s.text)).toEqual(['(S/)', '[IGV]']);
  });

  it('debería conservar cargas XSS como texto plano sin convertirlas en HTML', () => {
    const xssPayload = 'Texto <script>alert(1)</script> y <img src=x onerror=alert(2)> factura';
    const segments = splitHighlightSegments(xssPayload, 'script factura');

    expect(segments.map((s) => s.text).join('')).toBe(xssPayload);
    expect(segments.filter((s) => s.highlight).map((s) => s.text)).toEqual([
      'script',
      'script',
      'factura',
    ]);
  });

  it('debería manejar texto nulo o consulta vacía de forma segura', () => {
    expect(splitHighlightSegments(null, 'factura')).toEqual([]);
    expect(splitHighlightSegments('Contenido OCR', '   ')).toEqual([
      { text: 'Contenido OCR', highlight: false },
    ]);
  });
});
