import type { NextConfig } from "next";

const nextConfig: NextConfig = {
	/* config options here */
	output: "export",
	experimental: {
		agentFeedback: true,
		// Clip uploads are capped at 10 MB by the API; leave headroom for multipart.
		proxyClientMaxBodySize: "12mb",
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
