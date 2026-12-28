import { fileURLToPath } from 'node:url';
import { defineConfig } from 'vitest/config';

export default defineConfig({
  resolve: { alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) } },
  test: {
    environment: 'jsdom',
    include: ['src/**/*.test.{ts,tsx}'],
    restoreMocks: true,
    setupFiles: ['./vitest.setup.ts'],
    // 병렬 실행으로 CPU가 바쁘면 편집기 화면 테스트가 기본 제한 5초를 넘을 수 있어 늘린다.
    testTimeout: 15_000,
  },
});
