import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  output: "standalone",
  allowedDevOrigins: ["192.168.31.244"],

  async rewrites() {
    return [
      {
        source: "/api/:path*",
        destination: `${
            process.env.FLASHSEAT_GATEWAY_URL ||
            "http://127.0.0.1:8080"
        }/api/:path*`,
      },
    ];
  },
};

export default nextConfig;