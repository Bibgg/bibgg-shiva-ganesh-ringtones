// Supabase Edge Function: receives Cloudinary upload webhook and inserts into public.ringtones
// Deploy to Supabase Edge Functions and set env vars:
// SUPABASE_URL, SUPABASE_SERVICE_ROLE_KEY, CLOUDINARY_WEBHOOK_SECRET (optional)

import { serve } from "https://deno.land/std@0.224.0/http/server.ts";
import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";

function inferCategory(tags: string[] = [], folder = "", publicId = ""): "गणेश जी" | "शिव जी" {
  const combined = `${tags.join(" ")} ${folder} ${publicId}`.toLowerCase();
  if (
    combined.includes("shiva") ||
    combined.includes("shiv") ||
    combined.includes("mahadev") ||
    combined.includes("mrityunjaya") ||
    combined.includes("tandav") ||
    combined.includes("rudra") ||
    combined.includes("damaru")
  ) {
    return "शिव जी";
  }
  return "गणेश जी";
}

function formatTitleFromPublicId(publicId = ""): string {
  const clean = publicId.split("/").pop() || "भक्ति रिंगटोन";
  return clean.replace(/[-_]+/g, " ").trim();
}

serve(async (req: Request) => {
  if (req.method !== "POST") {
    return new Response(JSON.stringify({ error: "Method not allowed" }), {
      status: 405,
      headers: { "Content-Type": "application/json" },
    });
  }

  try {
    const payload = await req.json();

    // Cloudinary upload notification sends secure_url, public_id, duration, tags, folder/asset_folder
    const audioUrl: string | undefined = payload.secure_url || payload.url;
    const publicId: string = payload.public_id || "";

    if (!audioUrl || !publicId) {
      return new Response(
        JSON.stringify({ error: "Missing secure_url or public_id in webhook payload" }),
        { status: 400, headers: { "Content-Type": "application/json" } }
      );
    }

    const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
    const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";

    if (!supabaseUrl || !serviceRoleKey) {
      return new Response(
        JSON.stringify({ error: "Missing SUPABASE_URL or SUPABASE_SERVICE_ROLE_KEY" }),
        { status: 500, headers: { "Content-Type": "application/json" } }
      );
    }

    const supabase = createClient(supabaseUrl, serviceRoleKey);

    const tags: string[] = Array.isArray(payload.tags) ? payload.tags : [];
    const folder: string = payload.asset_folder || payload.folder || "";
    const category = inferCategory(tags, folder, publicId);
    const title = payload.context?.custom?.title || formatTitleFromPublicId(publicId);
    const mood = payload.context?.custom?.mood || "भक्ति / रिंगटोन";
    const toneType = payload.context?.custom?.tone_type || "Ringtone";
    const durationSec = Math.max(1, Math.round(Number(payload.duration) || 25));

    const row = {
      id: publicId.replace(/[^a-zA-Z0-9_-]/g, "_").slice(0, 120),
      title,
      category,
      mood,
      duration_sec: durationSec,
      audio_url: audioUrl,
      tone_type: toneType,
    };

    const { data, error } = await supabase
      .from("ringtones")
      .upsert(row, { onConflict: "id" })
      .select()
      .single();

    if (error) {
      return new Response(JSON.stringify({ error: error.message }), {
        status: 500,
        headers: { "Content-Type": "application/json" },
      });
    }

    return new Response(JSON.stringify({ ok: true, inserted: data }), {
      status: 200,
      headers: { "Content-Type": "application/json" },
    });
  } catch (err) {
    return new Response(
      JSON.stringify({ error: err instanceof Error ? err.message : "Invalid request" }),
      { status: 400, headers: { "Content-Type": "application/json" } }
    );
  }
});
