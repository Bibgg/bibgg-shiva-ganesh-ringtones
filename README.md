# Bibgg Ganesh & Shiva Ringtones App Starter

गणेश जी और शिव जी के मंत्र, स्तोत्र और ध्यान धुनों के लिए रिपॉजिटरी ढांचा।

## Auto-Sync Workflow (Cloudinary -> Cloudflare Worker -> Supabase -> Android App)
1. **Supabase Table:** `supabase/schema.sql` को Supabase SQL Editor में चलाकर `public.ringtones` टेबल बनाएं।
2. **Cloudflare Worker:** `cloudflare/worker.ts` और `cloudflare/wrangler.toml` के ज़रिए Cloudflare Worker डिप्लॉय करें और वहाँ `SUPABASE_URL` तथा `SUPABASE_SERVICE_ROLE_KEY` सेट करें।
3. **Cloudinary Upload Notification:** Cloudinary Console -> Settings -> Upload -> Notification URL में Cloudflare Worker का URL डालें ताकि अपलोड होते ही नया ऑडियो `public.ringtones` में सेव हो जाए।
4. **Android App:** अपना `SUPABASE_URL` और `SUPABASE_ANON_KEY` भरें; ऐप सीधे Supabase की `ringtones` टेबल से डेटा दिखाएगा।
