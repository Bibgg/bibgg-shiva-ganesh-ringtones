import { serve } from "https://deno.land/std@0.224.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";
type Category = "गणेश जी" | "शिव जी";
const SHIVA = ["shiva", "shiv", "mahadev", "mrityunjaya", "tandav", "rudra", "damaru"];
const GANESH = ["ganesh", "ganpati", "vakratunda", "ashtavinayak", "atharvashirsha"];
function inferCategory(tags: string[], folder: string, publicId: string, custom: Record<string, unknown>): Category {
  const text = [...tags, folder, publicId, String(custom.category ?? ""), String(custom.title ?? "")].join(" ").toLowerCase();
  if (SHIVA.some((word) => text.includes(word))) return "शिव जी";
  if (GANESH.some((word) => text.includes(word))) return "गणेश जी";
  return "गणेश जी";
}
function titleFromId(id: string): string {
  const leaf = id.split("/").filter(Boolean).pop() || "Bhakti Ringtone";
  return decodeURIComponent(leaf).replace(/\.[a-z0-9]{2,5}$/i, "").replace(/[_-]+/g, " ").replace(/\s+/g, " ").trim() || "भक्ति रिंगटोन";
}
function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}
async function validSignature(body: string, timestamp: string, signature: string, secret: string): Promise<boolean> {
  if (!timestamp || !signature || !secret) return false;
  const timestampSeconds = Number(timestamp);
  if (!Number.isFinite(timestampSeconds) || Math.abs(Date.now() / 1000 - timestampSeconds) > 3600) return false;
  const digest = await crypto.subtle.digest("SHA-1", new TextEncoder().encode(body + timestamp + secret));
  const expected = Array.from(new Uint8Array(digest)).map((b) => b.toString(16).padStart(2, "0")).join("");
  return expected.length === signature.length && expected.toLowerCase() === signature.toLowerCase();
}
serve(async (req) => {
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);
  const raw = await req.text();
  try {
    const secret = Deno.env.get("CLOUDINARY_API_SECRET") ?? "";
    if (!secret) return json({ error: "CLOUDINARY_API_SECRET must be configured before accepting uploads" }, 500);
    if (!await validSignature(raw, req.headers.get("X-Cld-Timestamp") ?? "", req.headers.get("X-Cld-Signature") ?? "", secret))
      return json({ error: "Invalid or expired Cloudinary signature" }, 401);
    const payload = JSON.parse(raw);
    const audioUrl = String(payload.secure_url ?? payload.url ?? "");
    const publicId = String(payload.public_id ?? "");
    if (!audioUrl.startsWith("https://") || !publicId) return json({ error: "secure_url and public_id are required" }, 400);
    const resourceType = String(payload.resource_type ?? "");
    if (resourceType && !["video", "raw"].includes(resourceType)) return json({ error: "Unsupported Cloudinary resource type" }, 415);
    const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
    const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
    if (!supabaseUrl || !serviceKey) return json({ error: "Supabase Edge Function secrets missing" }, 500);
    const tags = Array.isArray(payload.tags) ? payload.tags.map(String) : [];
    const folder = String(payload.asset_folder ?? payload.folder ?? "");
    const custom = (payload.context?.custom ?? {}) as Record<string, unknown>;
    const id = publicId.replace(/[^a-zA-Z0-9_-]/g, "_").slice(0, 120);
    const row = {
      id, title: String(custom.title ?? "").trim() || titleFromId(publicId),
      category: inferCategory(tags, folder, publicId, custom),
      mood: String(custom.mood ?? "भक्ति / ध्यान"),
      duration_sec: Math.max(1, Math.round(Number(payload.duration) || 25)),
      audio_url: audioUrl, tone_type: String(custom.tone_type ?? "Ringtone")
    };
    const supabase = createClient(supabaseUrl, serviceKey);
    const { data, error } = await supabase.from("ringtones").upsert(row, { onConflict: "id" }).select().single();
    if (error) return json({ error: error.message }, 500);
    return json({ ok: true, ringtone: data });
  } catch (error) {
    return json({ error: error instanceof Error ? error.message : "Invalid webhook payload" }, 400);
  }
});
