"use client";

import { useState } from "react";

interface CopyButtonProps {
	value: string;
	label?: string;
	className?: string;
}

export function CopyButton({
	value,
	label = "Copy",
	className = "",
}: CopyButtonProps) {
	const [state, setState] = useState<"idle" | "copied" | "failed">("idle");

	async function copy() {
		try {
			await navigator.clipboard.writeText(value);
			setState("copied");
		} catch {
			setState("failed");
		}
		window.setTimeout(() => setState("idle"), 1600);
	}

	return (
		<button
			type="button"
			onClick={copy}
			className={`inline-flex items-center gap-1.5 rounded-lg border border-black/10 bg-white px-2.5 py-1.5 text-xs font-medium text-zinc-700 transition hover:bg-zinc-50 active:scale-[0.98] dark:border-white/15 dark:bg-white/5 dark:text-zinc-200 dark:hover:bg-white/10 ${className}`}
		>
			{state === "copied" ? "Copied" : state === "failed" ? "Press ⌘C" : label}
		</button>
	);
}
