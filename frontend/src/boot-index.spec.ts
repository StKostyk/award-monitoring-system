import devIndex from './index.html' with { loader: 'text' };
import prodIndex from './index.prod.html' with { loader: 'text' };

const BOOT_SCRIPT = '    <script src="boot-preload.js" defer></script>\n';
const lines = (text: string): string => text.replaceAll('\r\n', '\n');

describe('production index', () => {
  it('ac23_1 equals the development index plus the boot preload script', () => {
    expect(lines(prodIndex)).toContain(BOOT_SCRIPT);
    expect(lines(prodIndex).replace(BOOT_SCRIPT, '')).toBe(lines(devIndex));
  });
});
