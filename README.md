# Bibgg भक्ति रिंगटोन — Native Android

Pure Kotlin + Jetpack Compose Android app. No WebView or HTML is used by the Android runtime.

## Configure Android
Set SUPABASE_URL and SUPABASE_ANON_KEY in root gradle.properties. Never embed the service-role key in Android.

## Supabase
1. Run supabase/schema.sql in the Supabase SQL Editor.
2. Deploy the cloudinary-webhook Edge Function with JWT verification disabled for Cloudinary delivery.
3. Supabase Edge Functions provide SUPABASE_URL and SUPABASE_SERVICE_ROLE_KEY at runtime.
4. Set CLOUDINARY_API_SECRET as a required Supabase Edge Function secret (for example with `supabase secrets set CLOUDINARY_API_SECRET=...`). The webhook rejects requests when the secret is missing, the signature is invalid, or the timestamp is older than one hour.

## Cloudinary
Webhook notification URL:
https://YOUR_PROJECT_REF.supabase.co/functions/v1/cloudinary-webhook

Add upload tags such as shiva, ganesh or tandav. Optional context custom fields: title, mood, tone_type. Records upsert using the Cloudinary public ID.

## Build
GitHub Actions builds assembleDebug on pushes and pull requests. Download the bibgg-bhakti-debug-apk artifact from the Actions run.
