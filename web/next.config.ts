import type { NextConfig } from 'next';

const apiOrigin = process.env.API_INTERNAL_URL || 'http://localhost:8080';

const nextConfig: NextConfig = {
  async rewrites() {
    return [
      { source: '/api/:path*', destination: `${apiOrigin}/api/:path*` },
      { source: '/ws/:path*', destination: `${apiOrigin}/ws/:path*` },
    ];
  },
};

export default nextConfig;
