"use client";

import { useEffect, useState } from "react";

/**
 * Wall-clock time on the client. Returns null during prerender/hydration so the
 * server-rendered countdown never disagrees with the browser.
 */
export function useNow(active = true): number | null {
	const [now, setNow] = useState<number | null>(null);

	useEffect(() => {
		if (!active) {
			return;
		}
		const tick = () => setNow(Date.now());
		const initial = window.setTimeout(tick, 0);
		const timer = window.setInterval(tick, 1000);
		return () => {
			window.clearTimeout(initial);
			window.clearInterval(timer);
		};
	}, [active]);

	return now;
}
