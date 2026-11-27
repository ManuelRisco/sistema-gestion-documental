import { FileSizePipe } from './file-size.pipe';

describe('FileSizePipe', () => {
  const pipe = new FileSizePipe();

  it('debería devolver "0 B" para null, undefined, cero o valores negativos', () => {
    expect(pipe.transform(null)).toBe('0 B');
    expect(pipe.transform(undefined)).toBe('0 B');
    expect(pipe.transform(0)).toBe('0 B');
    expect(pipe.transform(-512)).toBe('0 B');
  });

  it('debería formatear correctamente bytes, KB y MB', () => {
    expect(pipe.transform(512)).toBe('512 B');
    expect(pipe.transform(1024)).toBe('1.00 KB');
    expect(pipe.transform(1536, 1)).toBe('1.5 KB');
    expect(pipe.transform(5 * 1024 * 1024)).toBe('5.00 MB');
  });
});
