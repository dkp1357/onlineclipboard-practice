"use client";

import { useId, useRef, useState } from "react";

import { CopyButton } from "@/components/copy-button";
import {
	ApiError,
	createClip,
	deleteClip,
	formatBytes,
	formatRemaining,
	type ClipCreated,
} from "@/lib/clip-api";
import { useNow } from "@/lib/use-now";

const TEXT_LIMIT = 64 * 1024;
const FILE_LIMIT = 10 * 1024 * 1024;
const PASSWORD_LIMIT = 72;

const TTL_OPTIONS = [1, 5, 10, 15, 30, 60];

const inputClass =
	"w-full rounded-xl border border-black/10 bg-white px-3.5 py-2.5 text-sm text-zinc-900 outline-none transition placeholder:text-zinc-400 focus:border-emerald-500 focus:ring-4 focus:ring-emerald-500/10 dark:border-white/15 dark:bg-white/5 dark:text-zinc-100 dark:placeholder:text-zinc-500";

type Mode = "text" | "file";

export function CreateClipForm() {
	const id = useId();
	const fileInput = useRef<HTMLInputElement>(null);

	const [mode, setMode] = useState<Mode>("text");
	const [text, setText] = useState("");
	const [file, setFile] = useState<File | null>(null);
	const [ttl, setTtl] = useState("10");
	const [password, setPassword] = useState("");
	const [burnAfterRead, setBurnAfterRead] = useState(true);

	const [busy, setBusy] = useState(false);
	const [error, setError] = useState<string | null>(null);
	const [result, setResult] = useState<ClipCreated | null>(null);
	const [deleted, setDeleted] = useState(false);

	const byteLength = (value: string) => new TextEncoder().encode(value).length;

	function validate(): string | null {
		if (mode === "text") {
			if (!text.trim()) {
				return "Write something to share first.";
			}
			if (byteLength(text) > TEXT_LIMIT) {
				return `Text is too large (limit ${formatBytes(TEXT_LIMIT)}).`;
			}
		} else if (!file) {
			return "Choose a file to share first.";
		} else if (file.size > FILE_LIMIT) {
			return `File is too large (limit ${formatBytes(FILE_LIMIT)}).`;
		}
		if (byteLength(password) > PASSWORD_LIMIT) {
			return `Passwords longer than ${PASSWORD_LIMIT} bytes are not supported.`;
		}
		return null;
	}

	async function submit(event: React.FormEvent<HTMLFormElement>) {
		event.preventDefault();
		const invalid = validate();
		if (invalid) {
			setError(invalid);
			return;
		}

		setBusy(true);
		setError(null);
		try {
			const form = new FormData();
			if (mode === "text") {
				form.set("text", text);
			} else if (file) {
				form.set("file", file);
			}
			form.set("ttl_minutes", ttl);
			form.set("burn_after_read", String(burnAfterRead));
			if (password) {
				form.set("password", password);
			}
			setResult(await createClip(form));
			setDeleted(false);
		} catch (err) {
			setError(err instanceof ApiError ? err.message : "Something went wrong.");
		} finally {
			setBusy(false);
		}
	}

	function reset() {
		setResult(null);
		setDeleted(false);
		setError(null);
		setText("");
		setFile(null);
		setPassword("");
		setBurnAfterRead(true);
		setMode("text");
		if (fileInput.current) {
			fileInput.current.value = "";
		}
	}

	if (result) {
		return (
			<CreateResult
				result={result}
				deleted={deleted}
				onDelete={async () => {
					try {
						await deleteClip(result.code, result.owner_token);
						setDeleted(true);
					} catch (err) {
						setError(
							err instanceof ApiError
								? err.message
								: "Could not delete the clip.",
						);
					}
				}}
				onReset={reset}
			/>
		);
	}

	return (
		<form onSubmit={submit} className="space-y-6">
			<div className="grid grid-cols-2 gap-1 rounded-xl bg-zinc-100 p-1 dark:bg-white/5">
				{(["text", "file"] as const).map((value) => (
					<button
						key={value}
						type="button"
						onClick={() => setMode(value)}
						className={`rounded-lg px-3 py-2 text-sm font-medium transition ${
							mode === value
								? "bg-white text-zinc-900 shadow-sm dark:bg-white/15 dark:text-white"
								: "text-zinc-500 hover:text-zinc-800 dark:text-zinc-400 dark:hover:text-zinc-200"
						}`}
					>
						{value === "text" ? "Text" : "File"}
					</button>
				))}
			</div>

			{mode === "text" ? (
				<div className="space-y-2">
					<div className="flex items-baseline justify-between">
						<label htmlFor={`${id}-text`} className="text-sm font-medium">
							Text
						</label>
						<span
							className={`text-xs ${
								byteLength(text) > TEXT_LIMIT ? "text-red-600" : "text-zinc-500"
							}`}
						>
							{formatBytes(byteLength(text))} / {formatBytes(TEXT_LIMIT)}
						</span>
					</div>
					<textarea
						id={`${id}-text`}
						value={text}
						onChange={(event) => setText(event.target.value)}
						rows={7}
						placeholder="Paste a password, a command, a link — anything you only want to hand over once."
						className={`${inputClass} resize-y font-mono leading-6`}
					/>
				</div>
			) : (
				<div className="space-y-2">
					<label htmlFor={`${id}-file`} className="text-sm font-medium">
						File
					</label>
					<input
						ref={fileInput}
						id={`${id}-file`}
						type="file"
						onChange={(event) => setFile(event.target.files?.[0] ?? null)}
						className="block w-full cursor-pointer rounded-xl border border-dashed border-black/20 bg-white/60 p-4 text-sm text-zinc-600 file:mr-3 file:rounded-lg file:border-0 file:bg-zinc-900 file:px-3 file:py-1.5 file:text-xs file:font-medium file:text-white hover:border-emerald-500 dark:border-white/20 dark:bg-white/5 dark:text-zinc-300 dark:file:bg-white dark:file:text-zinc-900"
					/>
					<p className="text-xs text-zinc-500">
						{file
							? `${file.name} · ${formatBytes(file.size)}`
							: `Up to ${formatBytes(FILE_LIMIT)}. Streamed once, never stored on your device.`}
					</p>
				</div>
			)}

			<div className="grid gap-4 sm:grid-cols-2">
				<div className="space-y-2">
					<label htmlFor={`${id}-ttl`} className="text-sm font-medium">
						Expires after
					</label>
					<select
						id={`${id}-ttl`}
						value={ttl}
						onChange={(event) => setTtl(event.target.value)}
						className={inputClass}
					>
						{TTL_OPTIONS.map((minutes) => (
							<option key={minutes} value={minutes}>
								{minutes} minute{minutes === 1 ? "" : "s"}
							</option>
						))}
					</select>
				</div>

				<div className="space-y-2">
					<label htmlFor={`${id}-password`} className="text-sm font-medium">
						Password{" "}
						<span className="font-normal text-zinc-500">(optional)</span>
					</label>
					<input
						id={`${id}-password`}
						type="password"
						value={password}
						onChange={(event) => setPassword(event.target.value)}
						autoComplete="new-password"
						placeholder="Leave empty for a public code"
						className={inputClass}
					/>
				</div>
			</div>

			<label className="flex cursor-pointer items-start gap-3 rounded-xl border border-black/10 bg-zinc-50/80 p-3.5 dark:border-white/10 dark:bg-white/[0.03]">
				<input
					type="checkbox"
					checked={burnAfterRead}
					onChange={(event) => setBurnAfterRead(event.target.checked)}
					className="mt-0.5 size-4 accent-emerald-600"
				/>
				<span className="text-sm">
					<span className="font-medium">Burn after read</span>
					<span className="block text-xs text-zinc-500">
						The clip is destroyed the moment it is opened, even if the download
						fails.
					</span>
				</span>
			</label>

			{error ? (
				<p
					role="alert"
					className="rounded-xl bg-red-50 px-3.5 py-2.5 text-sm text-red-700 dark:bg-red-500/10 dark:text-red-300"
				>
					{error}
				</p>
			) : null}

			<button
				type="submit"
				disabled={busy}
				className="w-full rounded-xl bg-emerald-600 px-4 py-3 text-sm font-semibold text-white shadow-sm transition hover:bg-emerald-500 active:scale-[0.99] disabled:cursor-not-allowed disabled:opacity-60"
			>
				{busy ? "Creating…" : "Create clip"}
			</button>
		</form>
	);
}

function CreateResult({
	result,
	deleted,
	onDelete,
	onReset,
}: {
	result: ClipCreated;
	deleted: boolean;
	onDelete: () => void;
	onReset: () => void;
}) {
	const now = useNow(!deleted);

	return (
		<div className="space-y-5">
			<div className="text-center">
				<p className="text-xs font-medium tracking-widest text-zinc-500 uppercase">
					Your code
				</p>
				<div className="mt-2 flex items-center justify-center gap-3">
					<span className="font-mono text-5xl font-semibold tracking-[0.35em] text-zinc-900 dark:text-white">
						{result.code}
					</span>
					<CopyButton value={result.code} />
				</div>
				<p className="mt-2 text-sm text-zinc-500">
					{deleted ? (
						"This clip has been deleted."
					) : (
						<>
							Expires in{" "}
							<span className="font-medium text-zinc-700 dark:text-zinc-300">
								{now === null ? "…" : formatRemaining(result.expires_at, now)}
							</span>
							{result.burn_after_read ? " · burns after the first open" : ""}
						</>
					)}
				</p>
			</div>

			<div className="rounded-xl border border-amber-300/60 bg-amber-50 p-3.5 text-sm text-amber-900 dark:border-amber-400/20 dark:bg-amber-400/10 dark:text-amber-200">
				<p className="font-medium">Save your owner token</p>
				<p className="mt-0.5 text-xs">
					It is shown once. Keep it if you may want to delete the clip early.
				</p>
				<div className="mt-2 flex items-center gap-2">
					<code className="min-w-0 flex-1 truncate rounded-lg bg-white/70 px-2 py-1.5 font-mono text-[11px] text-amber-950 dark:bg-black/20 dark:text-amber-100">
						{result.owner_token}
					</code>
					<CopyButton value={result.owner_token} label="Copy" />
				</div>
			</div>

			<div className="flex flex-col gap-2 sm:flex-row">
				<button
					type="button"
					onClick={onReset}
					className="flex-1 rounded-xl bg-zinc-900 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-zinc-800 dark:bg-white dark:text-zinc-900 dark:hover:bg-zinc-200"
				>
					Create another
				</button>
				<button
					type="button"
					onClick={onDelete}
					disabled={deleted}
					className="rounded-xl border border-red-200 px-4 py-2.5 text-sm font-medium text-red-700 transition hover:bg-red-50 disabled:cursor-not-allowed disabled:opacity-50 dark:border-red-400/30 dark:text-red-300 dark:hover:bg-red-500/10"
				>
					{deleted ? "Deleted" : "Delete now"}
				</button>
			</div>
		</div>
	);
}
