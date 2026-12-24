import type { NextConfig } from 'next';

const nextConfig: NextConfig = {
  output: 'standalone',
  // 브라우저는 상대 경로만 부른다. 이 주소는 빌드할 때 정해진다
  async rewrites() {
    return [{ source: '/api/:path*', destination: `${process.env.BE_INTERNAL_URL}/api/:path*` }];
  },
  experimental: {
    // 20MB 파일 10개를 한 번에 올려도 잘리거나 끊기지 않게 한다. backend의 max-request-size와 맞춘다
    proxyClientMaxBodySize: '201mb',
    proxyTimeout: 300_000,
  },
};

export default nextConfig;
