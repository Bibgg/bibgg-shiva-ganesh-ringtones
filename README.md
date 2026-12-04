# Bibgg Ganesh & Shiva Ringtones App Starter

गणेश जी और शिव जी के मंत्र, स्तोत्र और ध्यान धुनों के लिए रिपॉजिटरी ढांचा।

## Auto-Sync Workflow (Cloudinary -> Supabase -> UI)
1. **Supabase Table:** `supabase/schema.sql` को Supabase SQL Editor में चलाकर `public.ringtones` टेबल बनाएं।
2. **Webhook Receiver:** `supabase/functions/cloudinary-webhook/index.ts` को Supabase Edge Function के रूप में डिप्लॉय करें (`--no-verify-jwt` के साथ, ताकि Cloudinary POST कर सके)।
3. **Cloudinary Upload Notification:** Cloudinary Console -> Settings -> Upload -> Notification URL में Edge Function का URL डालें ताकि अपलोड होते ही नया ऑडियो `public.ringtones` में सेव हो जाए।
4. **Frontend (`index.html`):** अपना `SUPABASE_URL` और `SUPABASE_ANON_KEY` भरें; ऐप सीधे Supabase की `ringtones` टेबल से डेटा दिखाएगा।
