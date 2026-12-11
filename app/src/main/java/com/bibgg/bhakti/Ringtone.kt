package com.bibgg.bhakti

data class Ringtone(
    val id: String, val title: String, val category: String, val mood: String,
    val durationSec: Int, val audioUrl: String, val toneType: String, val playsCount: Int = 0
)

val newLatestRingtones = listOf(
    Ringtone("latest-01", "श्री गणेश वंदना (Invocation of Ganesha)", "गणेश जी", "वंदना • आरंभ", 67, "asset:///ringtones/invocation_of_ganesha.mp3", "Ringtone"),
    Ringtone("latest-02", "गणपति भक्ति धुन — Gemini Music 2", "गणेश जी", "भक्ति • धुन", 68, "asset:///ringtones/gemini_music_2.mp3", "Ringtone"),
    Ringtone("latest-03", "Latest भक्ति गाना — Gemini Music", "भक्ति", "भक्ति • Latest", 176, "asset:///ringtones/gemini_music.mp3", "Ringtone"),
    Ringtone("latest-04", "भक्ति धुन — Gemini Music 1", "भक्ति", "ध्यान • धुन", 67, "asset:///ringtones/gemini_music_1.mp3", "Ringtone")
)

val sampleRingtones = listOf(
    Ringtone("ganesh-01", "वक्रतुण्ड महाकाय", "गणेश जी", "शांत • आरंभ", 25, "https://res.cloudinary.com/demo/video/upload/sample.mp3", "Ringtone"),
    Ringtone("ganesh-02", "ॐ गं गणपतये नमः", "गणेश जी", "भक्ति • लय", 24, "https://res.cloudinary.com/demo/video/upload/sample.mp3", "Notification"),
    Ringtone("ganesh-03", "विघ्नहर्ता गजानन वंदना", "गणेश जी", "ध्यान • वाद्य", 28, "https://res.cloudinary.com/demo/video/upload/sample.mp3", "Alarm"),
    Ringtone("ganesh-04", "गणपति अथर्वशीर्ष अंश", "गणेश जी", "वैदिक • शक्ति", 26, "https://res.cloudinary.com/demo/video/upload/sample.mp3", "Ringtone"),
    Ringtone("shiva-01", "महामृत्युंजय मंत्र", "शिव जी", "गंभीर • ध्यान", 27, "https://res.cloudinary.com/demo/video/upload/sample.mp3", "Alarm"),
    Ringtone("shiva-02", "ॐ नमः शिवाय चैंट", "शिव जी", "शांत • मंत्र", 22, "https://res.cloudinary.com/demo/video/upload/sample.mp3", "Notification"),
    Ringtone("shiva-03", "शिव तांडव स्तोत्र अंश", "शिव जी", "ऊर्जा • ओज", 25, "https://res.cloudinary.com/demo/video/upload/sample.mp3", "Ringtone"),
    Ringtone("shiva-04", "डमरू एवं हिमालयी ध्यान धुन", "शिव जी", "वाद्य • शांति", 24, "https://res.cloudinary.com/demo/video/upload/sample.mp3", "Meditation")
)
