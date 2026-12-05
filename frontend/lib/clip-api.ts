const API_BASE = (process.env.NEXT_PUBLIC_API_URL ?? "").replace(/\/+$/, "");

export type ClipKind = "TEXT" | "FILE";

export interface ClipCreated {
	code: string;
	expires_at: string;
	owner_token: string;
	password_protected: boolean;
	burn_after_read: boolean;
}

export interface ClipMeta {
	kind: ClipKind;
	size_bytes: number;
	file_name: string | null;
	requires_password: boolean;
	burn_after_read: boolean;
	expires_at: string;
}

export interface ClipText {
	kind: "TEXT";
	text: string;
}

export class ApiError extends Error {
	readonly status: number;
	readonly fields: Record<string, string>;

	constructor(
		status: number,
		message: string,
		fields: Record<string, string> = {},
	) {
		super(message);
		this.name = "ApiError";
		this.status = status;
		this.fields = fields;
	}
}

interface ProblemBody {
	detail?: string;
	title?: string;
	errors?: Record<string, string>;
	attempts_remaining?: number;
}

async function toApiError(response: Response): Promise<ApiError> {
	let body: ProblemBody = {};
	try {
		body = (await response.json()) as ProblemBody;
	} catch {
		// The proxy or a crash may return a non-JSON body.
	}

	if (response.status === 429) {
		const retryAfter = response.headers.get("Retry-After");
		const suffix = retryAfter
			? ` Try again in ${retryAfter}s.`
			: " Try again shortly.";
		return new ApiError(429, `Too many requests.${suffix}`);
	}

	if (response.status === 403 && typeof body.attempts_remaining === "number") {
		return new ApiError(
			403,
			body.attempts_remaining > 0
				? `Wrong password. ${body.attempts_remaining} attempt(s) left.`
				: "This clip is locked after too many wrong passwords.",
			body.errors ?? {},
		);
	}

	const message =
		body.detail ??
		body.title ??
		(response.status === 413
			? "That payload is too large."
			: "The request could not be completed.");
	return new ApiError(response.status, message, body.errors ?? {});
}

async function request(input: string, init?: RequestInit): Promise<Response> {
	const url = input.startsWith("http") ? input : `${API_BASE}${input}`;
	let response: Response;
	try {
		response = await fetch(url, { ...init, cache: "no-store" });
	} catch {
		throw new ApiError(0, "Could not reach the server. Is the API running?");
	}
	if (!response.ok) {
		throw await toApiError(response);
	}
	return response;
}

export async function createClip(form: FormData): Promise<ClipCreated> {
	const response = await request("/api/clips", { method: "POST", body: form });
	return (await response.json()) as ClipCreated;
}

export async function fetchClipMeta(code: string): Promise<ClipMeta> {
	const response = await request(`/api/clips/${code}/meta`);
	return (await response.json()) as ClipMeta;
}

export async function accessTextClip(
	code: string,
	password: string,
): Promise<ClipText> {
	const response = await request(`/api/clips/${code}/access`, {
		method: "POST",
		headers: { "Content-Type": "application/json" },
		body: JSON.stringify(password ? { password } : {}),
	});
	return (await response.json()) as ClipText;
}

export async function accessFileClip(
	code: string,
	password: string,
): Promise<{ blob: Blob; fileName: string }> {
	const response = await request(`/api/clips/${code}/access`, {
		method: "POST",
		headers: { "Content-Type": "application/json" },
		body: JSON.stringify(password ? { password } : {}),
	});
	const disposition = response.headers.get("Content-Disposition");
	const fileName = fileNameFromDisposition(disposition) ?? "download";
	return { blob: await response.blob(), fileName };
}

export async function deleteClip(
	code: string,
	ownerToken: string,
): Promise<void> {
	await request(`/api/clips/${code}`, {
		method: "DELETE",
		headers: { "X-Owner-Token": ownerToken },
	});
}

function fileNameFromDisposition(disposition: string | null): string | null {
	if (!disposition) {
		return null;
	}
	const encoded = /filename\*=UTF-8''([^;]+)/i.exec(disposition);
	if (encoded?.[1]) {
		try {
			return decodeURIComponent(encoded[1]);
		} catch {
			return encoded[1];
		}
	}
	const plain = /filename="?([^";]+)"?/i.exec(disposition);
	return plain?.[1] ?? null;
}

export function formatBytes(bytes: number): string {
	if (bytes < 1024) {
		return `${bytes} B`;
	}
	if (bytes < 1024 * 1024) {
		return `${(bytes / 1024).toFixed(1)} KB`;
	}
	return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
}

export function formatRemaining(expiresAt: string, now: number): string {
	const remaining = new Date(expiresAt).getTime() - now;
	if (remaining <= 0) {
		return "expired";
	}
	const totalSeconds = Math.floor(remaining / 1000);
	const minutes = Math.floor(totalSeconds / 60);
	const seconds = totalSeconds % 60;
	if (minutes === 0) {
		return `${seconds}s`;
	}
	return `${minutes}m ${seconds.toString().padStart(2, "0")}s`;
}
