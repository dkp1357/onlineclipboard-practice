import type { NextConfig } from "next";

const backendOrigin = process.env.BACKEND_ORIGIN ?? "http://127.0.0.1:8080";

const nextConfig: NextConfig = {
	/* config options here */
	output: "standalone",
	experimental: {
		agentFeedback: true,

		// Clip uploads are capped at 10 MB by the API; leave headroom for multipart.
		proxyClientMaxBodySize: "12mb",
	},
	cacheComponents: true,
	partialPrefetching: true,

	async rewrites() {
		return [
			{
				source: "/api/:path*",
				destination: `${backendOrigin}/api/:path*`,
			},
		];
	},

	turbopack: {
		rules: {
			"*.css": {
				loaders: ["@tailwindcss/turbopack"],
				as: "*.css",
			},
		},
	},
};

export default nextConfig;
