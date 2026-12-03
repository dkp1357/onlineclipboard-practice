"use client";

import { useState } from "react";

import { CreateClipForm } from "@/components/create-clip-form";
import { OpenClipForm } from "@/components/open-clip-form";

type Tab = "create" | "open";

export function ClipWorkspace() {
	const [tab, setTab] = useState<Tab>("create");

	return (
		<div className="w-full max-w-xl">
			<div className="mb-6 flex rounded-2xl border border-black/10 bg-white/70 p-1.5 shadow-sm backdrop-blur dark:border-white/10 dark:bg-white/[0.04]">
				{(
					[
						{
							value: "create",
							label: "Create a clip",
							hint: "Share something new",
						},
						{ value: "open", label: "Open a clip", hint: "I have a code" },
					] as const
				).map((item) => (
					<button
						key={item.value}
						type="button"
						onClick={() => setTab(item.value)}
						aria-pressed={tab === item.value}
						className={`flex-1 rounded-xl px-4 py-2.5 text-left transition ${
							tab === item.value
								? "bg-zinc-900 text-white shadow-sm dark:bg-white dark:text-zinc-900"
								: "text-zinc-600 hover:bg-black/[0.03] dark:text-zinc-400 dark:hover:bg-white/[0.05]"
						}`}
					>
						<span className="block text-sm font-semibold">{item.label}</span>
						<span
							className={`block text-[11px] ${
								tab === item.value
									? "text-white/60 dark:text-zinc-600"
									: "text-zinc-400 dark:text-zinc-500"
							}`}
						>
							{item.hint}
						</span>
					</button>
				))}
			</div>

			<div className="rounded-3xl border border-black/10 bg-white/85 p-6 shadow-xl shadow-black/[0.04] backdrop-blur sm:p-8 dark:border-white/10 dark:bg-white/[0.04] dark:shadow-black/40">
				{tab === "create" ? <CreateClipForm /> : <OpenClipForm />}
			</div>

			<p className="mx-auto mt-5 max-w-md text-center text-xs leading-5 text-zinc-500">
				Codes are 4 digits and can be guessed. Add a password for anything
				private. Clips are deleted on expiry, after opening, or when the owner
				deletes them.
			</p>
		</div>
	);
}
