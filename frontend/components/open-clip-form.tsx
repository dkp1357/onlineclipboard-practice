"use client";

import { useId, useState } from "react";

import { CopyButton } from "@/components/copy-button";
import {
	ApiError,
	accessFileClip,
	accessTextClip,
	fetchClipMeta,
	formatBytes,
	formatRemaining,
	type ClipMeta,
} from "@/lib/clip-api";
import { useNow } from "@/lib/use-now";

const inputClass =
	"w-full rounded-xl border border-black/10 bg-white px-3.5 py-2.5 text-sm text-zinc-900 outline-none transition placeholder:text-zinc-400 focus:border-emerald-500 focus:ring-4 focus:ring-emerald-500/10 dark:border-white/15 dark:bg-white/5 dark:text-zinc-100 dark:placeholder:text-zinc-500";

type Opened =
	| { kind: "text"; text: string }
	| { kind: "file"; fileName: string };

export function OpenClipForm() {
	const id = useId();

	const [code, setCode] = useState("");
	const [meta, setMeta] = useState<ClipMeta | null>(null);
	const [password, setPassword] = useState("");
	const [opened, setOpened] = useState<Opened | null>(null);
	const [consumed, setConsumed] = useState(false);
	const [busy, setBusy] = useState(false);
	const [error, setError] = useState<string | null>(null);

	const now = useNow();

	function reset() {
		setCode("");
		setMeta(null);
		setPassword("");
		setOpened(null);
		setConsumed(false);
		setError(null);
	}

	async function lookup(event: React.FormEvent<HTMLFormElement>) {
		event.preventDefault();
		if (!/^\d{4}$/.test(code)) {
			setError("Enter the 4-digit code.");
			return;
		}
		setBusy(true);
		setError(null);
		setOpened(null);
		setConsumed(false);
		try {
			setMeta(await fetchClipMeta(code));
		} catch (err) {
			setMeta(null);
			setError(
				err instanceof ApiError && err.status === 404
					? "No clip with that code. It may have expired, been opened, or never existed."
					: err instanceof ApiError
						? err.message
						: "Could not look up that code.",
			);
		} finally {
			setBusy(false);
		}
	}

	async function open() {
		if (!meta) {
			return;
		}
		setBusy(true);
		setError(null);
		try {
			if (meta.kind === "TEXT") {
				const clip = await accessTextClip(code, password);
				setOpened({ kind: "text", text: clip.text });
			} else {
				const { blob, fileName } = await accessFileClip(code, password);
				triggerDownload(blob, fileName || meta.file_name || "download");
				setOpened({
					kind: "file",
					fileName: fileName || meta.file_name || "download",
				});
			}
			if (meta.burn_after_read) {
				setConsumed(true);
			}
		} catch (err) {
			setError(
				err instanceof ApiError ? err.message : "Could not open the clip.",
			);
		} finally {
			setBusy(false);
		}
	}

	if (opened) {
		return (
			<div className="space-y-4">
				{opened.kind === "text" ? (
					<>
						<div className="flex items-center justify-between">
							<p className="text-sm font-medium">Clipboard contents</p>
							<CopyButton value={opened.text} label="Copy text" />
						</div>
						<pre className="max-h-[26rem] overflow-auto rounded-xl border border-black/10 bg-white p-4 font-mono text-sm leading-6 whitespace-pre-wrap break-words text-zinc-900 dark:border-white/10 dark:bg-black/30 dark:text-zinc-100">
							{opened.text}
						</pre>
					</>
				) : (
					<div className="rounded-xl border border-emerald-300/50 bg-emerald-50 p-4 text-sm text-emerald-900 dark:border-emerald-400/20 dark:bg-emerald-400/10 dark:text-emerald-200">
						<p className="font-medium">Download started</p>
						<p className="mt-0.5 text-xs break-all">{opened.fileName}</p>
					</div>
				)}

				<p className="text-xs text-zinc-500">
					{consumed
						? "This clip was burn-after-read and is now gone. The bytes above are the only copy."
						: "This clip stays available until it expires."}
				</p>

				<button
					type="button"
					onClick={reset}
					className="w-full rounded-xl bg-zinc-900 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-zinc-800 dark:bg-white dark:text-zinc-900 dark:hover:bg-zinc-200"
				>
					Open another clip
				</button>
			</div>
		);
	}

	return (
		<div className="space-y-5">
			<form onSubmit={lookup} className="space-y-3">
				<label htmlFor={`${id}-code`} className="text-sm font-medium">
					4-digit code
				</label>
				<div className="flex gap-2">
					<input
						id={`${id}-code`}
						value={code}
						onChange={(event) => {
							setCode(event.target.value.replace(/\D/g, "").slice(0, 4));
							setMeta(null);
							setError(null);
						}}
						inputMode="numeric"
						autoComplete="one-time-code"
						placeholder="0000"
						className={`${inputClass} text-center font-mono text-2xl tracking-[0.5em]`}
					/>
					<button
						type="submit"
						disabled={busy || code.length !== 4}
						className="shrink-0 rounded-xl bg-zinc-900 px-5 text-sm font-semibold text-white transition hover:bg-zinc-800 disabled:cursor-not-allowed disabled:opacity-50 dark:bg-white dark:text-zinc-900 dark:hover:bg-zinc-200"
					>
						{busy && !meta ? "Looking…" : "Look up"}
					</button>
				</div>
			</form>

			{error ? (
				<p
					role="alert"
					className="rounded-xl bg-red-50 px-3.5 py-2.5 text-sm text-red-700 dark:bg-red-500/10 dark:text-red-300"
				>
					{error}
				</p>
			) : null}

			{meta ? (
				<div className="space-y-4 rounded-xl border border-black/10 bg-zinc-50/80 p-4 dark:border-white/10 dark:bg-white/[0.03]">
					<div className="flex items-start justify-between gap-3">
						<div>
							<p className="text-sm font-medium">
								{meta.kind === "TEXT" ? "Text clip" : "File clip"}
							</p>
							<p className="mt-0.5 text-xs text-zinc-500">
								{meta.kind === "TEXT"
									? `${formatBytes(meta.size_bytes)} of text`
									: `${meta.file_name ?? "download"} · ${formatBytes(meta.size_bytes)}`}
							</p>
						</div>
						<div className="text-right text-xs text-zinc-500">
							<p>
								{now === null ? "…" : formatRemaining(meta.expires_at, now)}{" "}
								left
							</p>
							{meta.burn_after_read ? (
								<p className="mt-0.5 font-medium text-amber-700 dark:text-amber-300">
									Burns after opening
								</p>
							) : null}
						</div>
					</div>

					{meta.requires_password ? (
						<div className="space-y-2">
							<label htmlFor={`${id}-password`} className="text-sm font-medium">
								Password
							</label>
							<input
								id={`${id}-password`}
								type="password"
								value={password}
								onChange={(event) => setPassword(event.target.value)}
								autoComplete="off"
								autoFocus
								className={inputClass}
							/>
						</div>
					) : null}

					<button
						type="button"
						onClick={open}
						disabled={busy || (meta.requires_password && password.length === 0)}
						className="w-full rounded-xl bg-emerald-600 px-4 py-3 text-sm font-semibold text-white shadow-sm transition hover:bg-emerald-500 active:scale-[0.99] disabled:cursor-not-allowed disabled:opacity-60"
					>
						{busy
							? "Opening…"
							: meta.kind === "TEXT"
								? "Reveal text"
								: "Download file"}
					</button>
					<p className="text-center text-xs text-zinc-500">
						{meta.burn_after_read
							? "Opening destroys this clip permanently."
							: "Opening does not destroy this clip."}
					</p>
				</div>
			) : null}
		</div>
	);
}

function triggerDownload(blob: Blob, fileName: string) {
	const url = URL.createObjectURL(blob);
	const link = document.createElement("a");
	link.href = url;
	link.download = fileName;
	document.body.appendChild(link);
	link.click();
	link.remove();
	window.setTimeout(() => URL.revokeObjectURL(url), 30_000);
}
