import { ClipWorkspace } from "@/components/clip-workspace";

export default function Home() {
	return (
		<main className="relative flex flex-1 flex-col items-center px-5 py-10 sm:py-16">
			<div
				aria-hidden
				className="pointer-events-none absolute inset-x-0 top-0 -z-10 h-[28rem] bg-[radial-gradient(60%_60%_at_50%_0%,rgba(16,185,129,0.14),transparent_70%)]"
			/>

			<header className="mb-8 flex w-full max-w-xl items-center justify-between">
				<div className="flex items-center gap-2.5">
					<span className="grid size-8 place-items-center rounded-lg bg-emerald-600 font-mono text-sm font-bold text-white shadow-sm">
						C
					</span>
					<span className="text-sm font-semibold tracking-tight">
						Clipboard
					</span>
				</div>
				<a
					href="https://github.com"
					className="text-xs font-medium text-zinc-500 transition hover:text-zinc-800 dark:hover:text-zinc-200"
				>
					Source code
				</a>
			</header>

			<div className="mb-8 text-center">
				<h1 className="text-3xl font-semibold tracking-tight text-balance sm:text-4xl">
					Share something once.
				</h1>
				<p className="mx-auto mt-2 max-w-md text-sm leading-6 text-zinc-600 text-pretty dark:text-zinc-400">
					A one-time clipboard for secrets, files, and links. Pick a 4-digit
					code, hand it over, and let it disappear.
				</p>
			</div>

			<ClipWorkspace />

			<footer className="mt-10 flex items-center gap-2 text-[11px] text-zinc-400">
				<span className="size-1.5 rounded-full bg-emerald-500" />
				Text up to 64 KB · files up to 10 MB · 1–60 minute expiry
			</footer>
		</main>
	);
}
