import type { NextConfig } from 'next';

const apiOrigin = process.env.API_INTERNAL_URL || 'http://localhost:8080';
const livekitOrigin = process.env.LIVEKIT_INTERNAL_URL || 'http://localhost:7880';

const nextConfig: NextConfig = {
  async rewrites() {
    return [
      { source: '/api/:path*', destination: `${apiOrigin}/api/:path*` },
      { source: '/ws/:path*', destination: `${apiOrigin}/ws/:path*` },
      { source: '/livekit-signal/:path*', destination: `${livekitOrigin}/:path*` },
    ];
  },
};

export default nextConfig;
