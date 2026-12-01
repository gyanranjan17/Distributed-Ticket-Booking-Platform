import path from "node:path";
import { fileURLToPath } from "node:url";
import type { NextConfig } from "next";

const projectRoot = path.dirname(fileURLToPath(import.meta.url));

const nextConfig: NextConfig = {
  output: "standalone",
  turbopack: {
    root: projectRoot,
  },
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
